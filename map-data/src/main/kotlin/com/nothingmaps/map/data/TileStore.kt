package com.nothingmaps.map.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Bytes de teselas MVT: primero la caché en disco y, si no está, la red. Bloqueante: llamar desde un hilo de fondo.
 *
 * - [tileJsonUrl] es un TileJSON (OpenFreeMap: `https://tiles.openfreemap.org/planet`). De él sale la plantilla
 *   `…/{z}/{x}/{y}.pbf`, que OpenFreeMap cambia con cada volcado semanal: se vuelve a pedir cada [TEMPLATE_TTL_MS].
 * - La caché son ficheros `z/x/y.pbf` bajo [cacheDir], con tope [maxBytes] y expulsión de los menos usados (LRU por
 *   fecha de último acceso, que es la fecha de modificación del fichero).
 */
class TileStore(
    private val client: OkHttpClient,
    private val cacheDir: File,
    private val tileJsonUrl: String = OPENFREEMAP_PLANET,
    private val maxBytes: Long = 200L * 1024 * 1024,
) {
    @Volatile private var template: String? = null
    @Volatile private var templateAt = 0L
    private val templateLock = Any()
    private val trimLock = Any()
    private var bytesSinceTrim = 0L

    /** Bytes de la tesela, o null si no existe (404: mar abierto, fuera de cobertura). Lanza IOException sin red. */
    @Throws(IOException::class)
    fun load(id: TileId): ByteArray? {
        val file = fileOf(id)
        if (file.isFile) {
            val age = System.currentTimeMillis() - file.lastModified()
            if (age < MAX_AGE_MS) {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                if (bytes != null) {
                    if (age > TOUCH_AFTER_MS) file.setLastModified(System.currentTimeMillis())
                    return if (bytes.isEmpty()) null else bytes
                }
            }
        }
        val bytes = try {
            fetch(id)
        } catch (e: IOException) {
            // Sin red: vale una copia caducada antes que nada.
            val stale = if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
            if (stale != null) return if (stale.isEmpty()) null else stale
            throw e
        }
        write(file, bytes ?: ByteArray(0)) // un fichero vacío recuerda el 404
        return bytes
    }

    fun isCached(id: TileId): Boolean = fileOf(id).isFile

    private fun fileOf(id: TileId) = File(cacheDir, "${id.z}/${id.x}/${id.y}.pbf")

    private fun fetch(id: TileId): ByteArray? {
        val url = template().replace("{z}", id.z.toString()).replace("{x}", id.x.toString()).replace("{y}", id.y.toString())
        client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (resp.code == 404 || resp.code == 204) return null
            if (!resp.isSuccessful) {
                if (resp.code == 410 || resp.code == 403) template = null // volcado retirado: pedir la plantilla nueva
                throw IOException("HTTP ${resp.code} en $url")
            }
            return resp.body.bytes()
        }
    }

    private fun template(): String {
        val now = System.currentTimeMillis()
        template?.let { if (now - templateAt < TEMPLATE_TTL_MS) return it }
        synchronized(templateLock) {
            template?.let { if (now - templateAt < TEMPLATE_TTL_MS) return it }
            val saved = File(cacheDir, "tilejson.txt")
            val fresh = try {
                client.newCall(Request.Builder().url(tileJsonUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} en $tileJsonUrl")
                    parseTemplate(resp.body.string()) ?: throw IOException("TileJSON sin «tiles»")
                }
            } catch (e: IOException) {
                // Sin red: la última plantilla conocida sirve para que la caché siga funcionando.
                val old = if (saved.isFile) saved.readText().trim() else ""
                if (old.isEmpty()) throw e
                template = old
                templateAt = now - TEMPLATE_TTL_MS + 60_000 // reintenta en un minuto
                return old
            }
            cacheDir.mkdirs()
            runCatching { saved.writeText(fresh) }
            template = fresh
            templateAt = now
            return fresh
        }
    }

    private fun write(file: File, bytes: ByteArray) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp" + System.nanoTime())
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
            }
        }
        val trim = synchronized(trimLock) {
            bytesSinceTrim += bytes.size + 4096
            if (bytesSinceTrim > TRIM_EVERY_BYTES) { bytesSinceTrim = 0; true } else false
        }
        if (trim) trim()
    }

    /** Borra las teselas menos usadas hasta quedar por debajo del 90 % de [maxBytes]. */
    fun trim() {
        synchronized(trimLock) {
            val files = cacheDir.walkTopDown().filter { it.isFile && it.name.endsWith(".pbf") }.toMutableList()
            var total = files.sumOf { it.length() + 4096 }
            if (total <= maxBytes) return
            files.sortBy { it.lastModified() }
            val target = maxBytes * 9 / 10
            for (f in files) {
                if (total <= target) break
                val len = f.length() + 4096
                if (f.delete()) total -= len
            }
        }
    }

    companion object {
        const val OPENFREEMAP_PLANET = "https://tiles.openfreemap.org/planet"
        private const val TEMPLATE_TTL_MS = 6L * 3600 * 1000
        private const val MAX_AGE_MS = 30L * 24 * 3600 * 1000
        private const val TOUCH_AFTER_MS = 24L * 3600 * 1000
        private const val TRIM_EVERY_BYTES = 16L * 1024 * 1024

        private val TILES_RE = Regex("\"tiles\"\\s*:\\s*\\[\\s*\"([^\"]+)\"")

        internal fun parseTemplate(tileJson: String): String? =
            TILES_RE.find(tileJson)?.groupValues?.get(1)?.replace("\\/", "/")
    }
}
