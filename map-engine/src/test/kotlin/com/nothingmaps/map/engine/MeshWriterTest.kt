package com.nothingmaps.map.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteOrder

class MeshWriterTest {
    @Test
    fun formatoDelVertice() {
        val w = MeshWriter(2)
        w.vertex(1, 10f, 20f, 3.5f, 11, 1f, -1f, 0f)
        val mesh = w.build()
        assertEquals(listOf(0, 1), mesh.passCount.toList())
        assertEquals(listOf(0, 0), mesh.passStart.toList())
        val b = mesh.chunks.single().duplicate().order(ByteOrder.nativeOrder())
        assertEquals(16, b.limit())
        assertEquals(10f, b.getFloat(0))
        assertEquals(20f, b.getFloat(4))
        assertEquals(3.5f, b.getFloat(8))
        assertEquals(127, b.get(12).toInt())
        assertEquals(-127, b.get(13).toInt())
        assertEquals(0, b.get(14).toInt())
        assertEquals(11, b.get(15).toInt())
    }

    @Test
    fun muchosVerticesEnVariosTrozosYPasadasSeguidas() {
        val w = MeshWriter(3)
        repeat(50_000) { i -> w.triangle(i % 3, 0f, 0f, 1f, 0f, 0f, 1f, i.toFloat(), 1) }
        val mesh = w.build()
        assertEquals(150_000, mesh.vertexCount)
        assertTrue(mesh.chunks.size > 3)
        assertEquals(mesh.vertexCount.toLong() * 16, mesh.chunks.sumOf { it.limit().toLong() })
        assertEquals(listOf(0, mesh.passCount[0], mesh.passCount[0] + mesh.passCount[1]), mesh.passStart.toList())
        assertFalse(mesh.truncated)
        // El orden se conserva: el primer vértice de la pasada 1 es el del triángulo i = 1.
        var offset = mesh.passStart[1].toLong() * 16
        for (c in mesh.chunks) {
            if (offset < c.limit()) {
                assertEquals(1f, c.duplicate().order(ByteOrder.nativeOrder()).getFloat(offset.toInt() + 8))
                break
            }
            offset -= c.limit()
        }
    }

    @Test
    fun elTopeDescartaPrimitivasEnteras() {
        val w = MeshWriter(2, maxVertices = 100)
        repeat(40) { w.triangle(it % 2, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1) }
        w.walls(0, floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f), 0f, 5f, 2) // 24 vértices: ya no caben
        w.polygon(1, listOf(floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)), 0f, 3)
        val mesh = w.build()
        assertTrue(mesh.truncated)
        assertEquals(99, mesh.vertexCount) // 33 triángulos enteros
        for (c in mesh.passCount) assertEquals(0, c % 3)
    }
}
