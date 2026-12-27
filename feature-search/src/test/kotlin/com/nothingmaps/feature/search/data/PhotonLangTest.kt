package com.nothingmaps.feature.search.data

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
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
 * `lang` de Photon según la interfaz: el público solo admite default/de/en/fr, así que inglés → `en` y portugués →
 * sin `lang` (con `pt` respondería 400). El español (`es` con reintento) está en [PhotonGeocoderRepositoryTest].
 */
class PhotonLangTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val olmar = LatLng(37.1524, -1.8945)

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("photon/$name")!!.readBytes().toString(Charsets.UTF_8)

    private fun repository(server: MockWebServer): PhotonGeocoderRepository {
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return PhotonGeocoderRepository(retrofit.create(PhotonApi::class.java))
    }

    private fun firstTarget(lang: Lang): String {
        Lang.forced = lang
        try {
            val server = MockWebServer()
            server.start()
            repeat(4) { server.enqueue(MockResponse(code = 200, body = fixture("search_castillo_olmar.json"))) }
            runTest { repository(server).search("castillo", olmar, 10).getOrThrow() }
            val target = server.takeRequest().target
            server.close()
            return target
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun ingles_pide_lang_en() {
        assertTrue(firstTarget(Lang.EN).contains("lang=en"))
    }

    @Test
    fun portugues_no_manda_lang() {
        assertTrue(!firstTarget(Lang.PT).contains("lang="))
        assertTrue(!firstTarget(Lang.PT_PT).contains("lang="))
    }
}
