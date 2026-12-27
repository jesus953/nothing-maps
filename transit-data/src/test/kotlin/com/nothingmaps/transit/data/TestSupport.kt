package com.nothingmaps.transit.data

import com.nothingmaps.transit.data.di.TransitModule
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

/** Respuestas grabadas en `src/test/resources/transitous/` (UTF-8, recortadas). */
internal object Fixtures {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    fun text(name: String): String =
        requireNotNull(Fixtures::class.java.getResource("/transitous/$name")) { "falta la fixture $name" }.readText(Charsets.UTF_8)

    inline fun <reified T> read(name: String): T = json.decodeFromString(text(name))
}

/**
 * Servidor falso dentro de OkHttp (sin puerto ni red): contesta según la ruta y apunta cada petición para poder
 * comprobar qué parámetros salen hacia Transitous.
 */
internal class FakeTransitous : Interceptor {
    val requests = mutableListOf<Request>()

    /** Ruta («api/v6/plan») + petición → (código, cuerpo). */
    var handler: (path: String, request: Request) -> Pair<Int, String> = { _, _ -> 404 to """{"error":"sin respuesta"}""" }

    /** Si no es null, cada petición falla con esta excepción (red caída). */
    var failure: IOException? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        requests += request
        failure?.let { throw it }
        val (code, body) = handler(request.url.encodedPath.removePrefix("/"), request)
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            // Como Transitous: «application/json» sin charset; el cuerpo va en UTF-8.
            .body(body.toByteArray(Charsets.UTF_8).toResponseBody("application/json".toMediaType()))
            .build()
    }

    fun paths(): List<String> = requests.map { it.url.encodedPath.removePrefix("/") }

    fun api(): MotisApi = TransitModule.buildApi(TransitModule.buildClient(this))
}
