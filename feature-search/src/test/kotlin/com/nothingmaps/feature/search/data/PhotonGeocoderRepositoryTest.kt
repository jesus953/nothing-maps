package com.nothingmaps.feature.search.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Tests con MockWebServer sobre las fixtures reales grabadas en testdata/photon/ (T3.3, D-26). */
class PhotonGeocoderRepositoryTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val olmar = LatLng(37.1524, -1.8945)

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("photon/$name")
            ?: error("No se encuentra el fixture photon/$name (ver testdata/README.md)")
        return stream.readBytes().toString(Charsets.UTF_8)
    }

    private fun repository(server: MockWebServer): PhotonGeocoderRepository {
        val client = OkHttpClient.Builder().build()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return PhotonGeocoderRepository(retrofit.create(PhotonApi::class.java))
    }

    @Test
    fun lang_es_rechazado_reintenta_sin_lang() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 400, body = fixture("search_castillo_olmar_lang_rechazado.json")))
        server.enqueue(MockResponse(code = 200, body = fixture("search_castillo_olmar.json")))
        val repo = repository(server)

        val results = repo.search("castillo", olmar, 10).getOrThrow()

        assertEquals(10, results.size)
        assertEquals(2, server.requestCount)
        val firstRequest = server.takeRequest()
        val secondRequest = server.takeRequest()
        assertTrue(firstRequest.target.contains("lang=es"))
        assertTrue(!secondRequest.target.contains("lang="))

        server.close()
    }

    @Test
    fun mapea_osm_a_poicategory_con_etiqueta_en_espanol() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("search_ayuntamiento_olmar.json")))
        val repo = repository(server)

        val results = repo.search("ayuntamiento", olmar, 10).getOrThrow()
        val ayuntamientoOlmar = results.first { it.place.name == "Ayuntamiento de Olmar" }

        assertEquals(PlaceKind.POI, ayuntamientoOlmar.place.kind)
        assertEquals(PoiCategory.AYUNTAMIENTO, ayuntamientoOlmar.place.category)
        assertEquals("Ayuntamiento", ayuntamientoOlmar.place.categoryLabel)
        assertTrue(ayuntamientoOlmar.distanceM != null && ayuntamientoOlmar.distanceM!! < 200.0)

        server.close()
    }

    @Test
    fun favorece_los_resultados_cercanos_sin_esconder_los_lejanos() = runTest {
        // Fixture real (T7.2): Photon devuelve primero "Ayuntamiento de Almería" (a 62 km de Olmar) y
        // después el de Olmar (a menos de 200 m). Tras reordenar por cercanía, el de Olmar va primero
        // y el de Almería se sigue viendo, solo que más abajo.
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("search_ayuntamiento_olmar.json")))
        val repo = repository(server)

        val results = repo.search("ayuntamiento", olmar, 10).getOrThrow()

        assertEquals("Ayuntamiento de Olmar", results.first().place.name)
        assertTrue(results.any { it.place.name == "Ayuntamiento de Almería" })

        server.close()
    }

    @Test
    fun reverse_devuelve_el_lugar_mas_cercano() = runTest {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = fixture("reverse_olmar.json")))
        val repo = repository(server)

        val place = repo.reverse(olmar).getOrThrow()

        assertEquals("Olmar", place?.name)
        assertEquals(PlaceKind.LOCALIDAD, place?.kind)
        assertEquals(OsmType.RELATION, place?.osm?.type)
        assertEquals(343167L, place?.osm?.id)

        server.close()
    }
}
