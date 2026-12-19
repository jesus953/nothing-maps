package com.nothingmaps.core.map.thumbnail

import com.nothingmaps.core.model.LatLng
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThumbnailCacheTest {
    private val dir: File = Files.createTempDirectory("thumbs").toFile()
    private val cache = ThumbnailCache(File(dir, "thumbs"))

    @Test
    fun unPngPorCoordenadaA5DecimalesZoomYTamano() {
        val olmar = LatLng(37.152381, -1.894761)
        assertEquals("v1_37.15238_-1.89476_z16.0_294.png", cache.fileFor(olmar, 294, 16.0).name)
        // El mismo sitio con ruido en el 6.º decimal es la misma miniatura; otro tamaño o zoom, otra.
        assertEquals(cache.fileFor(olmar, 294, 16.0), cache.fileFor(LatLng(37.1523812, -1.8947608), 294, 16.0))
        assertTrue(cache.fileFor(olmar, 294, 16.0) != cache.fileFor(olmar, 336, 16.0))
        assertTrue(cache.fileFor(olmar, 294, 16.0) != cache.fileFor(olmar, 294, 15.0))
    }

    @Test
    fun seEscribeSinDejarTemporalesYSeReutiliza() {
        val file = cache.fileFor(LatLng(37.15, -1.89), 294, 16.0)
        assertFalse(file.exists())
        cache.writeAtomically(file) { it.write(byteArrayOf(1, 2, 3)) }
        assertTrue(file.isFile)
        assertEquals(listOf(file.name), file.parentFile!!.list()!!.toList())
        // Reescribir (otra foto del mismo sitio) sustituye el fichero.
        cache.writeAtomically(file) { it.write(byteArrayOf(4)) }
        assertEquals(listOf(4.toByte()), file.readBytes().toList())
    }
}
