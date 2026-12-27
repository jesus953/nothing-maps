package com.nothingmaps.map.engine

import android.opengl.GLES30
import android.util.Log
import com.nothingmaps.map.data.MvtDecoder
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.TileStore
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.Semaphore
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Tesela ya subida a la GPU. */
internal class GpuTile(
    val id: TileId, val vao: Int, val vbo: Int, val passStart: IntArray, val passCount: IntArray, val bytes: Int,
    val pois: List<TilePoi>,
) {
    var lastUsedFrame = 0L
}

/**
 * Pide, construye y guarda teselas. La descarga, la decodificación MVT y la generación de geometría van en hilos
 * de fondo; el hilo GL solo sube buffers ya hechos ([uploadReady]) y nunca espera a nadie.
 */
internal class TileManager(
    private val store: TileStore,
    private val builder: TileMeshBuilder,
    private val onTileReady: () -> Unit,
) {
    private class Result(val id: TileId, val mesh: TileMesh?, val failed: Boolean, val outOfMemory: Boolean = false)

    // Pila en vez de cola: lo último que se pide (lo que se está viendo ahora) se atiende primero.
    private val workQueue = object : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable): Boolean = offerFirst(e)
    }
    private val executor = ThreadPoolExecutor(THREADS, THREADS, 10, TimeUnit.SECONDS, workQueue) { r ->
        Thread(r, "tesela").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    private val results = ConcurrentLinkedQueue<Result>()

    // Decodificar y generar la malla de una tesela de ciudad pide decenas de MB del montón de Java: como mucho
    // [BUILDERS] a la vez (las descargas siguen yendo en paralelo). Con cuatro a la vez en el centro de Madrid se
    // agotaba la memoria y la app se cerraba.
    private val buildPermits = Semaphore(BUILDERS)

    // Solo el hilo GL toca estos tres.
    private val gpu = HashMap<TileId, GpuTile>()
    private val pending = HashSet<TileId>()
    private val retryAt = HashMap<TileId, Long>()
    /** Puesto de cada tesela en la última petición (0 = la más cercana al centro). Solo hilo GL. */
    private val rank = HashMap<TileId, Int>()

    /** Teselas que el último fotograma quería: un trabajo que ya no esté aquí se abandona sin descargar. */
    @Volatile private var wanted: Set<TileId> = emptySet()

    var gpuBytes = 0L
        private set
    val gpuTiles: Int get() = gpu.size
    val pendingCount: Int get() = pending.size

    fun get(id: TileId): GpuTile? = gpu[id]

    /** Marca lo que hace falta este fotograma y lanza lo que falte. */
    fun request(ids: List<TileId>, nowMs: Long) {
        wanted = HashSet(ids)
        rank.clear()
        ids.forEachIndexed { i, id -> rank[id] = i }
        for (id in ids) {
            if (gpu.containsKey(id) || id in pending) continue
            val retry = retryAt[id]
            if (retry != null && nowMs < retry) continue
            pending.add(id)
            executor.execute { work(id) }
        }
    }

    /**
     * Trabajo de una tesela en un hilo de fondo. NADA puede escaparse de aquí: una excepción (o un
     * `OutOfMemoryError` / `StackOverflowError`, que no son `Exception`) sin capturar en un hilo del ejecutor la
     * recoge el manejador por defecto de Android y cierra la app entera. Una tesela que falla se queda sin pintar y
     * se reintenta más tarde.
     */
    private fun work(id: TileId) {
        val result = try {
            if (id !in wanted) {
                Result(id, null, failed = false) // abandonada: se podrá volver a pedir
            } else {
                val bytes = store.load(id)
                if (id !in wanted) {
                    Result(id, null, failed = false) // ya no se ve: no se gasta memoria en ella
                } else {
                    buildPermits.acquire()
                    try {
                        val tile = bytes?.let { MvtDecoder.decode(it, builder.layers) }
                        Result(id, builder.build(id, tile), failed = false)
                    } finally {
                        buildPermits.release()
                    }
                }
            }
        } catch (e: InterruptedException) {
            Result(id, null, failed = false) // cierre del motor
        } catch (e: Throwable) {
            runCatching { Log.w(TAG, "tesela $id: ${e.javaClass.simpleName}: ${e.message}") }
            Result(id, null, failed = true, outOfMemory = e is OutOfMemoryError)
        }
        results.add(result)
        runCatching { onTileReady() }
    }

    /** Sube a la GPU las teselas terminadas, como mucho [maxBytes] por fotograma para no provocar tirones. */
    fun uploadReady(maxBytes: Int, nowMs: Long, frame: Long): Boolean {
        var budget = maxBytes
        var uploaded = false
        while (budget > 0) {
            val r = results.poll() ?: break
            pending.remove(r.id)
            val mesh = r.mesh
            if (mesh == null) {
                if (r.failed) retryAt[r.id] = nowMs + if (r.outOfMemory) RETRY_OOM_MS else RETRY_MS
                continue
            }
            gpu.remove(r.id)?.let { delete(it) }
            // Tope de memoria de vídeo: si no cabe ni soltando lo que no se ve, la tesela se queda sin pintar (la
            // tapa la bruma o la tesela madre) y se vuelve a intentar más tarde, en vez de pedirle al driver más y más.
            if (gpuBytes + mesh.bytes > HARD_GPU_BYTES) {
                evictForRoom(r.id, frame, nowMs, HARD_GPU_BYTES - mesh.bytes)
                if (gpuBytes + mesh.bytes > HARD_GPU_BYTES) {
                    retryAt[r.id] = nowMs + RETRY_FULL_MS
                    continue
                }
            }
            val t = upload(r.id, mesh)
            budget -= mesh.bytes
            if (t == null) {
                retryAt[r.id] = nowMs + RETRY_OOM_MS
                continue
            }
            retryAt.remove(r.id)
            t.lastUsedFrame = frame
            gpu[r.id] = t
            gpuBytes += t.bytes
            uploaded = true
        }
        return uploaded
    }

    val hasResults: Boolean get() = results.isNotEmpty()

    /** Sube la malla a un VBO. null si el driver se ha quedado sin memoria (no se pinta nunca un búfer a medias). */
    private fun upload(id: TileId, mesh: TileMesh): GpuTile? {
        val ids = IntArray(1)
        // Errores viejos (son banderas: se limpian al leerlas), para no confundirlos con los de esta subida.
        for (i in 0 until 8) if (GLES30.glGetError() == GLES30.GL_NO_ERROR) break
        GLES30.glGenVertexArrays(1, ids, 0)
        val vao = ids[0]
        GLES30.glGenBuffers(1, ids, 0)
        val vbo = ids[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.bytes, null, GLES30.GL_STATIC_DRAW)
        var offset = 0
        for (c in mesh.chunks) {
            val n = c.limit()
            if (n == 0) continue
            c.position(0)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, offset, n, c)
            offset += n
        }
        if (GLES30.glGetError() == GLES30.GL_OUT_OF_MEMORY) {
            Log.w(TAG, "tesela $id: sin memoria de vídeo para ${mesh.bytes / 1048576} MB")
            GLES30.glBindVertexArray(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
            GLES30.glDeleteBuffers(1, intArrayOf(vbo), 0)
            return null
        }
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, TileMesh.BYTES_PER_VERTEX, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_BYTE, true, TileMesh.BYTES_PER_VERTEX, 12)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return GpuTile(id, vao, vbo, mesh.passStart, mesh.passCount, mesh.bytes, mesh.pois)
    }

    private fun delete(t: GpuTile) {
        GLES30.glDeleteVertexArrays(1, intArrayOf(t.vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(t.vbo), 0)
        gpuBytes -= t.bytes
    }

    /** Suelta las teselas que llevan más tiempo sin pintarse cuando se pasa del presupuesto de memoria. */
    fun evict(frame: Long) {
        if (gpuBytes <= MAX_GPU_BYTES && gpu.size <= MAX_GPU_TILES) return
        val old = gpu.values.filter { frame - it.lastUsedFrame > 2 }.sortedBy { it.lastUsedFrame }
        for (t in old) {
            if (gpuBytes <= MAX_GPU_BYTES * 3 / 4 && gpu.size <= MAX_GPU_TILES * 3 / 4) break
            gpu.remove(t.id)
            delete(t)
        }
    }

    /**
     * Hace sitio para [id] hasta bajar de [target] bytes: primero las teselas que ya no se ven (la más vieja antes) y
     * luego las que se ven pero quedan más lejos que [id] (la más lejana antes). Las cercanas no se tocan nunca.
     */
    private fun evictForRoom(id: TileId, frame: Long, nowMs: Long, target: Long) {
        val old = gpu.values.filter { it.id !in rank && frame - it.lastUsedFrame > 2 }.sortedBy { it.lastUsedFrame }
        for (t in old) {
            if (gpuBytes <= target) return
            gpu.remove(t.id)
            delete(t)
        }
        val mine = rank[id] ?: return
        val far = gpu.values.filter { (rank[it.id] ?: -1) > mine }.sortedByDescending { rank[it.id] }
        for (t in far) {
            if (gpuBytes <= target) return
            gpu.remove(t.id)
            delete(t)
            retryAt[t.id] = nowMs + RETRY_FULL_MS // no rehacerla enseguida: volvería a no caber
        }
    }

    /** El contexto GL se ha perdido o se va a destruir: los identificadores ya no valen. */
    fun dropGpu(contextAlive: Boolean) {
        if (contextAlive) gpu.values.toList().forEach { delete(it) }
        gpu.clear()
        gpuBytes = 0
    }

    fun shutdown() {
        wanted = emptySet()
        executor.shutdownNow()
    }

    private companion object {
        const val TAG = "MapEngine"
        const val THREADS = 4
        const val RETRY_MS = 4000L
        /** Tras quedarse sin memoria se espera más: reintentarlo enseguida volvería a fallar. */
        const val RETRY_OOM_MS = 15_000L
        /** Tesela que no cabía en la memoria de vídeo: se reintenta cuando la cámara haya podido soltar otras. */
        const val RETRY_FULL_MS = 8000L
        const val BUILDERS = 2
        const val MAX_GPU_BYTES = 96L * 1024 * 1024
        /** Tope duro de geometría en la GPU: más allá, las teselas nuevas se quedan sin pintar. */
        const val HARD_GPU_BYTES = 224L * 1024 * 1024
        const val MAX_GPU_TILES = 160
    }
}
