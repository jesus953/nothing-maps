package com.nothingmaps.map.data

import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.ConcurrentHashMap

/**
 * Hace que el mapa crea que el servidor de teselas llega hasta [maxZoom] cuando en realidad acaba en
 * [parentZoom]: las teselas de más zoom se fabrican aquí, cortando la tesela madre con [TileSlicer].
 *
 * - El TileJSON pedido con `?nm_maxzoom=N` se pide sin ese parámetro y se devuelve con `maxzoom` = N.
 * - Una tesela `…/{z}/{x}/{y}.pbf` con z entre `parentZoom + 1` y `maxZoom` no se pide al servidor: se pide
 *   su madre (una sola vez; queda en la caché de disco de [parentCalls] y, ya leída, en memoria) y se corta.
 * - La madre pedida directamente (z = `parentZoom`) también sale por [parentCalls], para que una misma
 *   tesela no se descargue dos veces.
 * - Todo lo demás pasa sin tocar.
 *
 * No gasta más datos que antes: del servidor se baja exactamente lo mismo (las teselas z14). Lo que cambia es
 * que el motor del mapa recibe trozos pequeños y deja de procesar el barrio entero para pintar una calle.
 */
class TileSlicingInterceptor(
    /** Cliente con caché de disco por el que salen las teselas madre. */
    private val parentCalls: Call.Factory,
    private val hosts: Set<String> = setOf(DEFAULT_HOST),
    private val parentZoom: Int = 14,
    private val maxZoom: Int = DEFAULT_MAX_ZOOM,
    parentsInMemory: Int = 4,
    private val buffer: Int = TileSlicer.DEFAULT_BUFFER,
) : Interceptor {

    private class Parent(val parsed: TileSlicer.Parsed?, val cacheControl: String?, val expires: String?)

    private val memory = object : LinkedHashMap<String, Parent>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Parent>?): Boolean = size > parentsInMemory
    }
    private val locks = ConcurrentHashMap<String, Any>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (url.host !in hosts) return chain.proceed(request)

        url.queryParameter(MAX_ZOOM_PARAM)?.toIntOrNull()?.let { wanted ->
            return tileJson(chain, request, wanted)
        }

        val match = TILE_PATH.find(url.encodedPath) ?: return chain.proceed(request)
        val z = match.groupValues[2].toIntOrNull() ?: return chain.proceed(request)
        val x = match.groupValues[3].toIntOrNull() ?: return chain.proceed(request)
        val y = match.groupValues[4].toIntOrNull() ?: return chain.proceed(request)
        if (z == parentZoom) return parentCalls.newCall(request).execute()
        if (z < parentZoom || z > maxZoom) return chain.proceed(request)

        val dz = z - parentZoom
        val parentPath = "${match.groupValues[1]}/$parentZoom/${x shr dz}/${y shr dz}.pbf"
        val parentUrl = url.newBuilder().encodedPath(parentPath).build()
        val key = parentUrl.toString()

        var parent = synchronized(memory) { memory[key] }
        if (parent == null) {
            // Las hijas de una misma madre llegan a la vez: solo la primera la descarga y la lee.
            synchronized(locks.computeIfAbsent(key) { Any() }) {
                parent = synchronized(memory) { memory[key] }
                if (parent == null) {
                    val parentRequest = request.newBuilder().url(parentUrl)
                        .removeHeader("If-None-Match").removeHeader("If-Modified-Since").build()
                    val response = parentCalls.newCall(parentRequest).execute()
                    if (!response.isSuccessful) {
                        // 404 y compañía: que el mapa vea el mismo fallo que vería con la madre.
                        return response.newBuilder().request(request).build()
                    }
                    val bytes = response.use { it.body?.bytes() ?: ByteArray(0) }
                    val parsed = if (bytes.isEmpty()) null else TileSlicer.parse(bytes)
                    parent = Parent(parsed, response.header("Cache-Control"), response.header("Expires"))
                    synchronized(memory) { memory[key] = parent!! }
                }
            }
            locks.remove(key)
        }

        val p = parent!!
        val mask = (1 shl dz) - 1
        val body = p.parsed?.let { TileSlicer.slice(it, dz, x and mask, y and mask, buffer) } ?: ByteArray(0)
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", MVT)
            .apply {
                p.cacheControl?.let { header("Cache-Control", it) }
                p.expires?.let { header("Expires", it) }
            }
            .body(body.toResponseBody(MVT.toMediaType()))
            .build()
    }

    private fun tileJson(chain: Interceptor.Chain, request: Request, wanted: Int): Response {
        val realUrl = request.url.newBuilder().removeAllQueryParameters(MAX_ZOOM_PARAM).build()
        val response = chain.proceed(request.newBuilder().url(realUrl).build())
        if (!response.isSuccessful) return response.newBuilder().request(request).build()
        val contentType = response.body?.contentType()
        val text = response.use { it.body?.string().orEmpty() }
        // Solo se sube si el servidor acaba justo donde se espera; si un día cambia, se deja como venga.
        val patched = MAX_ZOOM_FIELD.replace(text) { m ->
            if (m.groupValues[1].toIntOrNull() == parentZoom) "\"maxzoom\":${wanted.coerceIn(parentZoom, maxZoom)}" else m.value
        }
        return response.newBuilder()
            .request(request)
            .removeHeader("Content-Length")
            .removeHeader("Content-Encoding")
            .body(patched.toResponseBody(contentType))
            .build()
    }

    companion object {
        const val DEFAULT_HOST = "tiles.openfreemap.org"
        const val DEFAULT_MAX_ZOOM = 17
        const val MAX_ZOOM_PARAM = "nm_maxzoom"
        private const val MVT = "application/vnd.mapbox-vector-tile"
        private val TILE_PATH = Regex("""^(.*)/(\d{1,2})/(\d+)/(\d+)\.pbf$""")
        private val MAX_ZOOM_FIELD = Regex(""""maxzoom"\s*:\s*(\d+)""")

        /** La dirección del TileJSON con la marca que activa el troceado. */
        fun slicedTileJsonUrl(url: String, maxZoom: Int = DEFAULT_MAX_ZOOM): String =
            url + (if ('?' in url) "&" else "?") + "$MAX_ZOOM_PARAM=$maxZoom"
    }
}
