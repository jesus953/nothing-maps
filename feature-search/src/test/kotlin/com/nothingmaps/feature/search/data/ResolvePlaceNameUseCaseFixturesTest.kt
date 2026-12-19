package com.nothingmaps.feature.search.data

import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * [ResolvePlaceNameUseCase] de extremo a extremo contra fixtures reales de Olmar grabadas de Photon (G.16, cambio
 * del cliente 2026-09-27), una por rama del orden de preferencia. Grabadas con `curl` a `photon.komoot.io` con
 * 1 s de pausa entre peticiones (ver testdata/README.md); `reverse_olmar.json` ya existía (T3.3).
 */
class ResolvePlaceNameUseCaseFixturesTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun fixture(name: String): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("photon/$name")
            ?: error("No se encuentra el fixture photon/$name (ver testdata/README.md)")
        return stream.readBytes().toString(Charsets.UTF_8)
    }

    private fun useCase(body: String): Pair<ResolvePlaceNameUseCase, MockWebServer> {
        val server = MockWebServer()
        server.start()
        server.enqueue(MockResponse(code = 200, body = body))
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        val repo = PhotonGeocoderRepository(retrofit.create(PhotonApi::class.java))
        return ResolvePlaceNameUseCase(repo) to server
    }

    @Test
    fun poi_real_a_menos_de_40_m_fuente_morisca_de_olmar() = runTest {
        val (resolve, server) = useCase(fixture("reverse_fuente_olmar.json"))

        val name = resolve(LatLng(37.15330, -1.89300))

        assertEquals("Fuente morisca de Olmar", name)
        server.close()
    }

    @Test
    fun calle_real_sin_numero_calle_canada() = runTest {
        val (resolve, server) = useCase(fixture("reverse_calle_olmar.json"))

        val name = resolve(LatLng(37.15168, -1.89535))

        assertEquals("Calle Cañada", name)
        server.close()
    }

    @Test
    fun localidad_real_olmar() = runTest {
        val (resolve, server) = useCase(fixture("reverse_olmar.json"))

        val name = resolve(LatLng(37.1524, -1.8945))

        assertEquals("Olmar", name)
        server.close()
    }

    @Test
    fun sin_resultados_reales_cae_a_coordenadas() = runTest {
        val (resolve, server) = useCase(fixture("reverse_vacio.json"))

        val name = resolve(LatLng(36.50000, -2.50000))

        assertEquals("36,50000, −2,50000", name)
        server.close()
    }
}
