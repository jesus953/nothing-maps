package com.nothingmaps.feature.search.data

import com.nothingmaps.core.domain.place.OpeningHours
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmRef
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.WheelchairAccess
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

/** Etiquetas OSM reales (testdata/osm/, API 0.6 con User-Agent propio) -> ficha, y el repositorio con su caché. */
class OsmPlaceDetailsTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun resource(path: String): String =
        javaClass.classLoader!!.getResourceAsStream(path)!!.readBytes().toString(Charsets.UTF_8)

    private fun tagsOf(fixture: String): Map<String, String> =
        json.decodeFromString<OsmElementsResponse>(resource("osm/$fixture")).elements.first().tags

    private val movistar = Place(
        id = "osm:N11921238906", name = "Movistar", position = LatLng(37.2, -1.8), kind = PlaceKind.POI,
        osm = OsmRef(OsmType.NODE, 11921238906),
    )
    private val iglesia = Place(
        id = "osm:W562887065", name = "Iglesia Parroquial de la Purísima Concepción", position = LatLng(37.1531, -1.8944),
        kind = PlaceKind.POI, osm = OsmRef(OsmType.WAY, 562887065),
    )

    @Test
    fun tienda_movistar_real_horario_telefono_web_direccion_y_categoria() {
        val details = OsmTagsMapper.toDetails(movistar, tagsOf("node_movistar_nira_playa.json"))

        assertEquals("Mo-Fr 09:00-14:00,17:00-20:00; Sa 09:00-14:00", details.openingHoursRaw)
        assertEquals("+34950617001", details.phone)
        assertEquals("https://tiendas.movistar.es/almeria/nira/tienda-movistar-las-marinas", details.website)
        assertEquals("Ronda de las Buganvillas · 04621 Nira Playa", details.address)
        assertEquals("Telecomunicaciones", details.categoryLabel)
        assertNull(details.cuisine)
        assertNull(details.wheelchair)

        // Y el horario real se interpreta: sábado 12:00 abierto hasta las 14:00; sábado 15:00 cerrado hasta el lunes.
        val hours = OpeningHours.parse(details.openingHoursRaw)!!
        val saturdayNoon = hours.stateAt(LocalDateTime.of(2026, 10, 3, 12, 0))
        assertTrue(saturdayNoon.isOpen)
        assertEquals(14, saturdayNoon.nextChange!!.hour)
        val saturdayAfternoon = hours.stateAt(LocalDateTime.of(2026, 10, 3, 15, 0))
        assertFalse(saturdayAfternoon.isOpen)
        assertEquals(9, saturdayAfternoon.nextChange!!.hour)
        assertEquals(java.time.DayOfWeek.MONDAY, saturdayAfternoon.nextChangeDay)
    }

    @Test
    fun iglesia_real_categoria_y_destacado_sin_inventar_datos() {
        val details = OsmTagsMapper.toDetails(iglesia, tagsOf("way_iglesia_olmar.json"))

        assertEquals("Iglesia", details.categoryLabel)
        assertNull(details.address) // sin addr:street no hay dirección (solo addr:city)
        assertNull(details.openingHoursRaw)
        assertNull(details.phone)
        assertNull(details.website)
        assertNull(details.highlight) // sin start_date no se inventa el siglo
    }

    @Test
    fun cocina_accesibilidad_wikipedia_descripcion_y_siglo() {
        val details = OsmTagsMapper.toDetails(
            movistar,
            mapOf(
                "amenity" to "restaurant", "cuisine" to "spanish;tapas;pizza;bbq_ribs_extra", "wheelchair" to "limited",
                "wikipedia" to "es:Castillo de Nira", "description" to "  Un sitio muy bueno  ", "historic" to "castle",
                "start_date" to "1565", "ele" to "104 m", "website" to "www.ejemplo.es", "phone" to "+34 950 00 00 00; +34 600",
            ),
        )

        assertEquals("Española · Tapas · Pizza", details.cuisine)
        assertEquals(WheelchairAccess.PARCIAL, details.wheelchair)
        assertEquals("https://es.wikipedia.org/wiki/Castillo_de_Nira", details.wikipediaUrl)
        assertEquals("Un sitio muy bueno", details.description)
        assertEquals("SIGLO XVI", details.highlight)
        assertEquals(104, details.elevationM)
        assertEquals("https://www.ejemplo.es", details.website)
        assertEquals("+34 950 00 00 00", details.phone)
        assertEquals("Restaurante", details.categoryLabel)
    }

    @Test
    fun la_web_solo_acepta_http_y_https() {
        assertNull(OsmTagsMapper.website(mapOf("website" to "javascript:alert(1)")))
        assertNull(OsmTagsMapper.website(mapOf("website" to "tel:+34950")))
        assertEquals("http://a.es", OsmTagsMapper.website(mapOf("contact:website" to "http://a.es")))
    }

    @Test
    fun lugares_de_culto_segun_religion_y_edificio() {
        fun label(vararg t: Pair<String, String>) = OsmTagsMapper.categoryLabel(mapOf("amenity" to "place_of_worship") + t)
        assertEquals("Mezquita", label("religion" to "muslim"))
        assertEquals("Ermita", label("religion" to "christian", "building" to "chapel"))
        assertEquals("Iglesia", label())
        assertEquals("Lugar de culto", label("religion" to "shinto"))
    }

    @Test
    fun una_estacion_de_metro_no_dice_estacion_de_tren_y_las_paradas_tienen_etiqueta() {
        assertEquals("Estación de metro", OsmTagsMapper.categoryLabel(mapOf("railway" to "station", "station" to "subway")))
        assertEquals("Estación de tren", OsmTagsMapper.categoryLabel(mapOf("railway" to "station", "train" to "yes")))
        assertEquals("Parada de tranvía", OsmTagsMapper.categoryLabel(mapOf("railway" to "tram_stop")))
        assertEquals("Parada de autobús", OsmTagsMapper.categoryLabel(mapOf("highway" to "bus_stop", "bench" to "yes")))
        assertEquals("Terminal de ferri", OsmTagsMapper.categoryLabel(mapOf("amenity" to "ferry_terminal")))
    }

    // ---- Repositorio ----------------------------------------------------------------------------------------

    private fun repository(server: MockWebServer): OsmPlaceDetailsRepository {
        fun retrofit() = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return OsmPlaceDetailsRepository(retrofit().create(OsmApi::class.java), retrofit().create(PhotonApi::class.java))
    }

    @Test
    fun con_osm_ref_consulta_la_api_y_la_segunda_vez_sale_de_la_cache() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.url.encodedPath == "/api/0.6/node/11921238906.json") {
                    MockResponse(code = 200, body = resource("osm/node_movistar_nira_playa.json"))
                } else {
                    MockResponse(code = 404, body = "")
                }
        }
        server.start()
        val repo = repository(server)

        val first = repo.details(movistar).getOrThrow()
        val second = repo.details(movistar).getOrThrow()

        assertEquals("+34950617001", first.phone)
        assertEquals(first, second)
        assertEquals(1, server.requestCount, "la segunda ficha no repite la petición")
        server.close()
    }

    @Test
    fun fallo_de_la_api_es_silencioso_result_failure_sin_excepcion() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(code = 404, body = "")
        }
        server.start()

        val result = repository(server).details(movistar)

        assertTrue(result.isFailure)
        server.close()
    }

    @Test
    fun poi_del_mapa_sin_osm_se_resuelve_por_nombre_cerca_con_photon_y_luego_se_piden_sus_etiquetas() = runTest {
        // Photon devuelve "Movistar" con osm_id; coordenadas del fixture de búsqueda real.
        val photonBody = resource("photon/search_movistar_olmar.json")
        val first = json.decodeFromString<PhotonFeatureCollection>(photonBody).features.first()
        val (lon, lat) = first.geometry.coordinates
        val tapped = Place(id = "geo:%.5f,%.5f".format(lat, lon), name = "Movistar", position = LatLng(lat + 0.0002, lon), kind = PlaceKind.POI)

        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.url.encodedPath == "/api/" -> MockResponse(code = 200, body = photonBody)
                request.url.encodedPath == "/api/0.6/node/${first.properties.osmId}.json" ->
                    MockResponse(code = 200, body = resource("osm/node_movistar_nira_playa.json"))
                else -> MockResponse(code = 404, body = "")
            }
        }
        server.start()
        val repo = repository(server)

        val details = repo.details(tapped).getOrThrow()

        assertEquals("+34950617001", details.phone)
        assertEquals(tapped, details.place)
        server.close()
    }

    @Test
    fun poi_del_mapa_sin_coincidencia_de_nombre_cerca_no_inventa_datos() = runTest {
        val photonBody = resource("photon/search_movistar_olmar.json")
        val tapped = Place(id = "geo:37.00000,-1.00000", name = "Movistar", position = LatLng(37.0, -1.0), kind = PlaceKind.POI)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(code = 200, body = photonBody)
        }
        server.start()

        assertTrue(repository(server).details(tapped).isFailure)
        server.close()
    }

    @Test
    fun una_parada_tocada_en_el_mapa_se_casa_con_la_parada_y_no_con_la_plaza_del_mismo_nombre() = runTest {
        // Caso real de Lisboa: el primer «Largo Trindade Coelho» de Photon es la plaza; la parada de tranvía va después.
        fun feature(id: Long, key: String, value: String) =
            """{"type":"Feature","geometry":{"type":"Point","coordinates":[-9.1436,38.7128]},"properties":{"osm_id":$id,""" +
                """"osm_type":"N","osm_key":"$key","osm_value":"$value","name":"Largo Trindade Coelho"}}"""
        val photonBody = """{"type":"FeatureCollection","features":[${feature(111, "place", "square")},${feature(222, "railway", "tram_stop")}]}"""
        fun element(id: Long, tags: String) = """{"elements":[{"type":"node","id":$id,"tags":{$tags}}]}"""
        val requested = mutableListOf<String>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                requested += path
                return when (path) {
                    "/api/" -> MockResponse(code = 200, body = photonBody)
                    "/api/0.6/node/111.json" -> MockResponse(code = 200, body = element(111, """"place":"square""""))
                    "/api/0.6/node/222.json" ->
                        MockResponse(code = 200, body = element(222, """"railway":"tram_stop","wheelchair":"yes""""))
                    else -> MockResponse(code = 404, body = "")
                }
            }
        }
        server.start()
        val position = LatLng(38.7128, -9.1436)
        val stop = Place(
            id = "geo:38.71280,-9.14360", name = "Largo Trindade Coelho", position = position, kind = PlaceKind.POI,
            category = PoiCategory.TRANVIA,
        )

        val details = repository(server).details(stop).getOrThrow()

        assertEquals("Parada de tranvía", details.categoryLabel)
        assertTrue("/api/0.6/node/222.json" in requested && "/api/0.6/node/111.json" !in requested, "pedido: $requested")

        // Un lugar que no es de transporte sigue cogiendo el primero, como siempre.
        requested.clear()
        val square = stop.copy(id = "geo:38.71281,-9.14360", category = PoiCategory.OTRO)
        repository(server).details(square).getOrThrow()
        assertTrue("/api/0.6/node/111.json" in requested, "pedido: $requested")
        server.close()
    }
}
