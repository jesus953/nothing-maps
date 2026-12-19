package com.nothingmaps.feature.routes.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Tests con MockWebServer sobre las fixtures reales grabadas en testdata/valhalla/ (T3.2, brief SS2, D-10, D-25):
 * maniobras (rotonda 26+27 fusionada), longitudes en metros, alternativa en coche, y errores de red mapeados a
 * `RoutingError`.
 */
class ValhallaRoutingRepositoryTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("valhalla/$name")
            ?: error("No se encuentra el fixture valhalla/$name (ver testdata/README.md)")
        return stream.readBytes().toString(Charsets.UTF_8)
    }

    private fun repository(server: MockWebServer): ValhallaRoutingRepository {
        val client = OkHttpClient.Builder().build()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return ValhallaRoutingRepository(retrofit.create(ValhallaApi::class.java), json)
    }

    private fun request(mode: TravelMode, alternates: Int = 0) = RouteRequest(
        origin = Waypoint(LatLng(37.1524, -1.8945), "Olmar"),
        destination = Waypoint(LatLng(37.2436, -1.8591), "Nira"),
        mode = mode,
        alternates = alternates,
    )

    @Test
    fun maniobras_se_mapean_y_la_rotonda_se_fusiona_con_exit_number() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("olmar_nira_auto.json")))
        val repo = repository(server)

        val route = repo.routes(request(TravelMode.COCHE)).getOrThrow().first()

        assertTrue(route.maneuvers.isNotEmpty())
        val roundabout = route.maneuvers.first { it.kind == ManeuverKind.ROTONDA }
        assertEquals(2, roundabout.exitNumber)   // "Enter the roundabout and take the 2nd exit..." (fixture)
        assertTrue(roundabout.instruction.startsWith("En la rotonda, toma la 2.ª salida"))
        // Textos propios (D-10): nunca el `instruction` en ingles de Valhalla.
        assertTrue(route.maneuvers.none { it.instruction.contains("roundabout", ignoreCase = true) })

        server.close()
    }

    @Test
    fun longitudes_se_convierten_de_km_a_metros() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("olmar_nira_pedestrian.json")))
        val repo = repository(server)

        val route = repo.routes(request(TravelMode.PIE)).getOrThrow().first()

        assertTrue(route.lengthM > 1_000.0, "esperada una ruta de varios km, lengthM=${route.lengthM}")
        assertEquals(route.lengthM, route.legs.first().lengthM)
        assertTrue(route.durationS > 0.0)

        server.close()
    }

    @Test
    fun coche_con_alternativa_devuelve_dos_rutas() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("olmar_nira_auto.json")))
        val repo = repository(server)

        val routes = repo.routes(request(TravelMode.COCHE, alternates = 1)).getOrThrow()

        assertEquals(2, routes.size)
        assertEquals(false, routes[0].isAlternative)
        assertEquals(true, routes[1].isAlternative)
        assertNotEquals(routes[0].id, routes[1].id)

        server.close()
    }

    @Test
    fun http_400_con_codigo_442_es_sin_ruta() = runTest {
        val server = MockWebServer()
        server.start()
        val body = """{"error_code":442,"error":"No path could be found for input","status_code":400,"status":"Bad Request"}"""
        server.enqueue(MockResponse(code = 400, body = body))
        val repo = repository(server)

        val error = (repo.routes(request(TravelMode.COCHE)).exceptionOrNull() as? RoutingException)?.error
        assertEquals(RoutingError.SinRuta, error)

        server.close()
    }

    @Test
    fun sin_dns_es_sin_conexion() = runTest {
        val fakeApi = object : ValhallaApi {
            override suspend fun route(body: ValhallaRouteRequestBody): ValhallaRouteResponse =
                throw UnknownHostException("valhalla1.openstreetmap.de")
            override suspend fun height(body: ValhallaHeightRequestBody): ValhallaHeightResponse =
                throw UnknownHostException("valhalla1.openstreetmap.de")
            override suspend fun traceAttributes(body: ValhallaTraceAttributesRequestBody): ValhallaTraceAttributesResponse =
                throw UnknownHostException("valhalla1.openstreetmap.de")
        }
        val repo = ValhallaRoutingRepository(fakeApi, json)

        val error = (repo.routes(request(TravelMode.COCHE)).exceptionOrNull() as? RoutingException)?.error
        assertEquals(RoutingError.SinConexion, error)
    }

    @Test
    fun elevation_parsea_el_perfil_de_height() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("olmar_nira_pedestrian.json")))
        val repo = repository(server)
        val route = repo.routes(request(TravelMode.PIE)).getOrThrow().first()

        val server2 = MockWebServer()
        server2.start()
        server2.enqueue(MockResponse(code = 200, body = fixture("height_olmar_nira_pedestrian.json")))
        val repo2 = repository(server2)

        val profile = repo2.elevation(route).getOrThrow()
        assertTrue(profile.samples.isNotEmpty())
        assertTrue(profile.maxM >= profile.minM)

        server.close()
        server2.close()
    }

    @Test
    fun elevationFor_reduce_la_traza_a_2000_puntos_y_pide_range() = runTest {
        var sent: ValhallaHeightRequestBody? = null
        val fakeApi = object : ValhallaApi {
            override suspend fun route(body: ValhallaRouteRequestBody): ValhallaRouteResponse = error("no usado")
            override suspend fun height(body: ValhallaHeightRequestBody): ValhallaHeightResponse {
                sent = body
                return ValhallaHeightResponse(rangeHeight = listOf(listOf(0.0, 10.0), listOf(20.0, 12.0), listOf(40.0, 11.0)))
            }
            override suspend fun traceAttributes(body: ValhallaTraceAttributesRequestBody): ValhallaTraceAttributesResponse =
                error("no usado")
        }
        val repo = ValhallaRoutingRepository(fakeApi, json)
        // 5000 puntos a ~1 m (una traza de 1 Hz larga).
        val trace = List(5_000) { i -> LatLng(37.15 + i * 0.00001, -1.89) }

        val profile = repo.elevationFor(trace).getOrThrow()

        val body = sent!!
        val points = com.nothingmaps.core.domain.Polyline6.decode(body.encodedPolyline)
        assertTrue(points.size <= 2_000, "se enviaron ${points.size} puntos")
        assertEquals(trace.first().lat, points.first().lat, 1e-6)
        assertEquals(trace.last().lat, points.last().lat, 1e-6)
        assertTrue(json.encodeToString(ValhallaHeightRequestBody.serializer(), body).contains("\"range\":true"))
        assertEquals(2.0, profile.ascentM, 1e-9)
        assertEquals(1.0, profile.descentM, 1e-9)
    }

    @Test
    fun elevationFor_con_menos_de_2_puntos_falla_sin_llamar() = runTest {
        val fakeApi = object : ValhallaApi {
            override suspend fun route(body: ValhallaRouteRequestBody): ValhallaRouteResponse = error("no usado")
            override suspend fun height(body: ValhallaHeightRequestBody): ValhallaHeightResponse = error("no debe llamarse")
            override suspend fun traceAttributes(body: ValhallaTraceAttributesRequestBody): ValhallaTraceAttributesResponse =
                error("no usado")
        }
        val repo = ValhallaRoutingRepository(fakeApi, json)
        assertTrue(repo.elevationFor(listOf(LatLng(37.0, -1.0))).isFailure)
    }

    @Test
    fun attributes_parsea_los_segmentos_de_trace_attributes() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("olmar_nira_pedestrian.json")))
        val repo = repository(server)
        val route = repo.routes(request(TravelMode.PIE)).getOrThrow().first()

        val server2 = MockWebServer()
        server2.start()
        server2.enqueue(MockResponse(code = 200, body = fixture("trace_attributes_olmar_nira_pedestrian.json")))
        val repo2 = repository(server2)

        val attributes = repo2.attributes(route).getOrThrow()
        assertTrue(attributes.segments.isNotEmpty())
        assertTrue(attributes.segments.last().endM > 0.0)

        server.close()
        server2.close()
    }
}
