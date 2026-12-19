package com.nothingmaps.map.engine

import android.opengl.GLES30
import android.util.Log
import com.nothingmaps.map.data.MvtDecoder
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.TileStore
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingDeque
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
    private class Result(val id: TileId, val mesh: TileMesh?, val failed: Boolean)

    // Pila en vez de cola: lo último que se pide (lo que se está viendo ahora) se atiende primero.
    private val workQueue = object : LinkedBlockingDeque<Runnable>() {
        override fun offer(e: Runnable): Boolean = offerFirst(e)
    }
    private val executor = ThreadPoolExecutor(THREADS, THREADS, 10, TimeUnit.SECONDS, workQueue) { r ->
        Thread(r, "tesela").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    private val results = ConcurrentLinkedQueue<Result>()

    // Solo el hilo GL toca estos tres.
    private val gpu = HashMap<TileId, GpuTile>()
    private val pending = HashSet<TileId>()
    private val retryAt = HashMap<TileId, Long>()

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
        for (id in ids) {
            if (gpu.containsKey(id) || id in pending) continue
            val retry = retryAt[id]
            if (retry != null && nowMs < retry) continue
            pending.add(id)
            executor.execute { work(id) }
        }
    }

    private fun work(id: TileId) {
        if (id !in wanted) {
            results.add(Result(id, null, failed = false)) // abandonada: se podrá volver a pedir
            onTileReady()
            return
        }
        val result = try {
            val bytes = store.load(id)
            val tile = bytes?.let { MvtDecoder.decode(it, builder.layers) }
            Result(id, builder.build(id, tile), failed = false)
        } catch (e: Exception) {
            Log.w(TAG, "tesela $id: ${e.javaClass.simpleName}: ${e.message}")
            Result(id, null, failed = true)
        }
        results.add(result)
        onTileReady()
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
                if (r.failed) retryAt[r.id] = nowMs + RETRY_MS
                continue
            }
            retryAt.remove(r.id)
            gpu.remove(r.id)?.let { delete(it) }
            val t = upload(r.id, mesh)
            t.lastUsedFrame = frame
            gpu[r.id] = t
            gpuBytes += t.bytes
            budget -= mesh.bytes
            uploaded = true
        }
        return uploaded
    }

    val hasResults: Boolean get() = results.isNotEmpty()

    private fun upload(id: TileId, mesh: TileMesh): GpuTile {
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        val vao = ids[0]
        GLES30.glGenBuffers(1, ids, 0)
        val vbo = ids[0]
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        mesh.vertices.position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.bytes, mesh.vertices, GLES30.GL_STATIC_DRAW)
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
        const val MAX_GPU_BYTES = 96L * 1024 * 1024
        const val MAX_GPU_TILES = 160
    }
}
