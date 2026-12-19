package com.nothingmaps.feature.search.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SearchResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Búsqueda de negocios y emblemáticos contra respuestas REALES de Photon grabadas cerca de Olmar
 * (37.1524, -1.8945) con `zoom=14&location_bias_scale=0.2&limit=20` y User-Agent propio (testdata/photon/).
 * El servidor de pruebas contesta según el texto `q` y deja anotadas las peticiones.
 */
class PhotonBusinessSearchTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val olmar = LatLng(37.1524, -1.8945)

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("photon/$name")
            ?: error("No se encuentra el fixture photon/$name (ver testdata/README.md)")
        return stream.readBytes().toString(Charsets.UTF_8)
    }

    /** `answers`: `q` → fixture. `q` desconocida → 404 para que un test falle si pide algo que no esperaba. */
    private fun server(answers: Map<String, String>): MockWebServer {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val q = request.url.queryParameter("q")
                val file = answers[q] ?: return MockResponse(code = 404, body = "{}")
                return MockResponse(code = 200, body = fixture(file))
            }
        }
        server.start()
        return server
    }

    private fun repository(server: MockWebServer): PhotonGeocoderRepository {
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return PhotonGeocoderRepository(retrofit.create(PhotonApi::class.java))
    }

    private fun List<SearchResult>.names() = map { it.place.name }

    @Test
    fun iglesia_cerca_de_olmar_pone_la_iglesia_de_olmar_y_no_una_calle_ni_una_parada() = runTest {
        val server = server(mapOf("iglesia" to "search_iglesia_olmar.json"))
        val results = repository(server).search("iglesia", olmar, 10).getOrThrow()

        assertEquals("Iglesia Parroquial de la Purísima Concepción", results.first().place.name)
        assertEquals(PlaceKind.POI, results.first().place.kind)
        assertEquals(PoiCategory.IGLESIA, results.first().place.category)
        assertEquals("Iglesia", results.first().place.categoryLabel)
        assertTrue(results.size <= 10, "se recorta al límite pedido tras reordenar")
        // Los primeros resultados son todos iglesias, ninguna calle ni parada.
        assertTrue(results.take(5).all { it.place.kind == PlaceKind.POI && it.place.category == PoiCategory.IGLESIA })
        // Pide el sesgo de cercanía de Photon y más resultados de los que se enseñan.
        val request = server.takeRequest()
        assertEquals("14", request.url.queryParameter("zoom"))
        assertEquals("0.2", request.url.queryParameter("location_bias_scale"))
        assertEquals("20", request.url.queryParameter("limit"))
        server.close()
    }

    @Test
    fun iglesia_con_la_primera_respuesta_mala_pide_tambien_con_osm_tag() = runTest {
        // Respuesta con calle y parada primero (el problema original): al no encabezarla una iglesia, se pide otra
        // vez con osm_tag=amenity:place_of_worship y las iglesias pasan delante.
        val bad = """{"type":"FeatureCollection","features":[
          {"type":"Feature","properties":{"osm_type":"W","osm_id":1,"osm_key":"highway","osm_value":"residential","type":"street","name":"Iglesia","city":"Almería"},"geometry":{"type":"Point","coordinates":[-2.28,36.89]}},
          {"type":"Feature","properties":{"osm_type":"N","osm_id":2,"osm_key":"highway","osm_value":"bus_stop","type":"other","name":"Iglesia","city":"Lorca"},"geometry":{"type":"Point","coordinates":[-1.7,37.67]}}
        ]}"""
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.queryParameter("osm_tag") != null) {
                    MockResponse(code = 200, body = fixture("search_iglesia_olmar.json"))
                } else {
                    MockResponse(code = 200, body = bad)
                }
        }
        server.start()

        val results = repository(server).search("iglesia", olmar, 10).getOrThrow()

        assertEquals("Iglesia Parroquial de la Purísima Concepción", results.first().place.name)
        // La calle «Iglesia» de Almería y la parada de Lorca quedan fuera de los 10 primeros.
        assertTrue(results.none { it.place.kind == PlaceKind.CALLE || it.place.category == PoiCategory.BUS })
        server.close()
    }

    @Test
    fun movistar_cerca_de_olmar_es_la_tienda_de_nira_playa_con_categoria_en_espanol() = runTest {
        val server = server(mapOf("movistar" to "search_movistar_olmar.json"))
        val results = repository(server).search("movistar", olmar, 10).getOrThrow()

        val first = results.first()
        assertEquals("Movistar", first.place.name)
        assertEquals("Nira Playa", first.place.locality)
        assertEquals(PlaceKind.POI, first.place.kind)
        assertEquals(PoiCategory.TIENDA, first.place.category)
        assertEquals("Telecomunicaciones", first.place.categoryLabel)
        assertEquals("osm:N11921238906", first.place.id)
        assertTrue(first.distanceM!! < 20_000.0)
        server.close()
    }

    @Test
    fun puertas_de_nira_deduce_la_localidad_y_busca_el_resto_alli() = runTest {
        val server = server(
            mapOf(
                "puertas de nira" to "search_puertas_de_nira_olmar.json",
                "puertas" to "search_puertas_nira_rest.json",
            ),
        )
        val results = repository(server).search("puertas de nira", olmar, 10).getOrThrow()

        assertEquals("Puertas de Nira", results.first().place.name)
        assertEquals(PoiCategory.CAFE, results.first().place.category)
        assertEquals("Nira", results.first().place.locality)
        // Segunda petición: el resto del texto sin la localidad, sesgado hacia Nira (no hacia Olmar).
        assertEquals(2, server.requestCount)
        val main = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("puertas de nira", main.url.queryParameter("q"))
        assertEquals("puertas", second.url.queryParameter("q"))
        assertEquals("14", second.url.queryParameter("zoom"))
        val biasLat = second.url.queryParameter("lat")!!.toDouble()
        assertTrue(biasLat > 37.18, "sesgo hacia Nira (37.25), no hacia Olmar (37.15): $biasLat")
        server.close()
    }

    @Test
    fun movistar_nira_prioriza_la_tienda_de_esa_localidad() = runTest {
        val server = server(
            mapOf(
                "movistar nira" to "search_movistar_nira_olmar.json",
                "movistar" to "search_movistar_nira_rest.json",
            ),
        )
        val results = repository(server).search("movistar nira", olmar, 10).getOrThrow()

        assertEquals("Nira Playa", results.first().place.locality)
        assertEquals("osm:N11921238906", results.first().place.id)
        assertEquals(results.map { it.place.id }.distinct().size, results.size, "sin duplicados al combinar las dos búsquedas")
        server.close()
    }

    @Test
    fun si_la_segunda_busqueda_falla_se_devuelve_la_primera() = runTest {
        // Solo responde a la consulta completa; la segunda ("puertas") da 404 → se ignora.
        val server = server(mapOf("puertas de nira" to "search_puertas_de_nira_olmar.json"))
        val results = repository(server).search("puertas de nira", olmar, 10).getOrThrow()

        assertEquals("Puertas de Nira", results.first().place.name)
        server.close()
    }

    @Test
    fun error_del_servidor_en_la_primera_peticion_se_reintenta_y_luego_falla_con_error() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(code = 503, body = "{}")
        }
        server.start()

        val result = repository(server).search("iglesia", olmar, 10)

        assertTrue(result.isFailure)
        assertEquals(3, server.requestCount, "1 intento + 2 reintentos con espera creciente")
        server.close()
    }

    @Test
    fun consulta_que_parece_una_direccion_no_busca_localidad() = runTest {
        val server = server(mapOf("calle mayor nira" to "search_puertas_de_nira_olmar.json"))
        repository(server).search("calle mayor nira", olmar, 10).getOrThrow()

        assertEquals(1, server.requestCount)
        server.close()
    }
}
