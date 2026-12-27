package com.nothingmaps.map.engine

import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.TileStore
import com.nothingmaps.map.data.VectorTile
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Un fallo al generar una tesela (hasta un `OutOfMemoryError`, que NO es una `Exception`) tiene que quedarse en esa
 * tesela. Antes se escapaba del hilo «tesela» y el manejador por defecto de Android cerraba la app.
 */
class TileManagerResilienceTest {
    private val uncaught = Collections.synchronizedList(ArrayList<Throwable>())
    private var previous: Thread.UncaughtExceptionHandler? = null
    private lateinit var cache: File

    @Before
    fun setUp() {
        previous = Thread.getDefaultUncaughtExceptionHandler()
        // En Android, el manejador por defecto mata el proceso: aquí solo se apunta.
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught.add(e) }
        cache = Files.createTempDirectory("teselas-prueba").toFile()
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previous)
        cache.deleteRecursively()
    }

    private fun failingBuilder(error: () -> Throwable) = object : TileMeshBuilder {
        override val layers = emptySet<String>()
        override val passes = listOf(PassSpec())
        override fun build(id: TileId, tile: VectorTile?): TileMesh = throw error()
    }

    private fun runWith(error: () -> Throwable) {
        val id = TileId(14, 8023, 6177)
        // Tesela en la caché de disco (vacía = «sin datos»): no hace falta red.
        File(cache, "14/8023/6177.pbf").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(0)) }
        val done = CountDownLatch(1)
        val tiles = TileManager(TileStore(OkHttpClient(), cache), failingBuilder(error)) { done.countDown() }
        try {
            tiles.request(listOf(id), nowMs = 0L)
            assertTrue("el hilo de la tesela no ha terminado", done.await(10, TimeUnit.SECONDS))
            Thread.sleep(200) // por si el error sale del hilo justo después
            assertEquals("nada puede escaparse del hilo de teselas", emptyList<Throwable>(), uncaught.toList())
            assertTrue(tiles.hasResults)
            tiles.uploadReady(Int.MAX_VALUE, nowMs = 0L, frame = 1L)
            assertNull("la tesela se queda sin pintar", tiles.get(id))
            assertEquals(0, tiles.pendingCount)
            // Y no se vuelve a pedir enseguida (se reintenta más tarde).
            tiles.request(listOf(id), nowMs = 100L)
            assertEquals(0, tiles.pendingCount)
        } finally {
            tiles.shutdown()
        }
    }

    @Test
    fun sinMemoriaNoCierraLaApp() = runWith { OutOfMemoryError("Failed to allocate a 100663312 byte allocation") }

    @Test
    fun pilaDesbordadaNoCierraLaApp() = runWith { StackOverflowError() }

    @Test
    fun excepcionNormalNoCierraLaApp() = runWith { IllegalStateException("geometría rota") }
}
