package com.nothingmaps.map.engine.skin

import com.nothingmaps.map.data.MvtDecoder
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.VectorTile
import com.nothingmaps.map.engine.TileMesh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La skin Minimapa con teselas reales de OpenFreeMap (guardadas en test/resources/teselas, con gzip).
 *
 * Antes del arreglo, la tesela z14 de la Puerta del Sol salía con 4.567.653 vértices (69,7 MB en un solo búfer, más
 * otro tanto en los arrays de trabajo): con cuatro hilos haciendo teselas así a la vez se agotaba el montón de Java
 * y la app se cerraba en Android Auto al entrar en una ciudad.
 */
class MinimapCityTileTest {
    private val builder = MinimapSkin.Builder()

    private fun load(name: String): VectorTile {
        val bytes = javaClass.getResourceAsStream("/teselas/$name")!!.use { it.readBytes() }
        return MvtDecoder.decode(bytes, builder.layers)
    }

    @Test
    fun teselaDeCiudadCabeEnElPresupuesto() {
        val mesh = builder.build(SOL, load("madrid-sol_14_8023_6177.pbf.gz"))
        // Como mucho 32 MB por tesela (2 millones de vértices); antes eran 69,7 MB.
        assertTrue("vértices: ${mesh.vertexCount}", mesh.vertexCount <= 2_000_000)
        assertTrue("bytes: ${mesh.bytes}", mesh.bytes <= 32 * 1024 * 1024)
        assertFalse("no debe hacer falta recortar a lo bruto", mesh.truncated)
        assertTrue("ha bajado el detalle", mesh.detail > 0)
        // Siguen estando los edificios, las calles y el suelo.
        assertTrue(mesh.passCount[MinimapSkin.P_BLDG] > 500_000)
        assertTrue(mesh.passCount[MinimapSkin.P_ROAD] > 10_000)
        assertEquals(6, mesh.passCount[MinimapSkin.P_GROUND])
        checkLayout(mesh)
    }

    @Test
    fun conTodoElDetalleNuncaPasaDelTopeDuro() {
        // Aunque se fuerce el detalle máximo, el tope duro manda: se recorta en vez de reservar sin límite.
        val mesh = builder.build(SOL, load("madrid-sol_14_8023_6177.pbf.gz"), 0)
        assertTrue(mesh.vertexCount <= MinimapSkin.MAX_TILE_VERTICES)
        assertTrue(mesh.truncated)
        checkLayout(mesh)
    }

    @Test
    fun puebloSaleConTodoElDetalle() {
        // En un pueblo (Níjar) no cambia nada: el mismo resultado que con el detalle completo forzado.
        val tile = load("nijar_14_8091_6379.pbf.gz")
        val auto = builder.build(NIJAR, tile)
        val full = builder.build(NIJAR, tile, 0)
        assertEquals(0, auto.detail)
        assertFalse(auto.truncated)
        assertTrue(auto.vertexCount > 10_000)
        assertEquals(full.passCount.toList(), auto.passCount.toList())
        assertEquals(bytesOf(full).toList(), bytesOf(auto).toList())
    }

    @Test
    fun elNivelDeDetalleBajaConLaDensidad() {
        assertEquals(0, MinimapSkin.detailFor(0, 1_000, 800))
        var prev = 0
        for (verts in listOf(10_000L, 30_000L, 50_000L, 80_000L, 120_000L, 400_000L)) {
            val d = MinimapSkin.detailFor(100_000, verts, verts * 8 / 10)
            assertTrue(d >= prev)
            prev = d
        }
        assertEquals(MinimapSkin.CORNER_SEGMENTS.size - 1, prev)
        for (d in 1 until MinimapSkin.CORNER_SEGMENTS.size) {
            assertTrue(MinimapSkin.buildingEstimate(d, 1000, 800) < MinimapSkin.buildingEstimate(d - 1, 1000, 800))
        }
    }

    /** Los trozos suman exactamente los vértices de las pasadas, y las pasadas van seguidas. */
    private fun checkLayout(mesh: TileMesh) {
        assertEquals(mesh.vertexCount.toLong() * TileMesh.BYTES_PER_VERTEX, mesh.chunks.sumOf { it.limit().toLong() })
        var s = 0
        for (p in mesh.passStart.indices) {
            assertEquals(s, mesh.passStart[p])
            assertEquals("pasada $p con triángulos enteros", 0, mesh.passCount[p] % 3)
            s += mesh.passCount[p]
        }
    }

    private fun bytesOf(mesh: TileMesh): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for (c in mesh.chunks) {
            val d = c.duplicate()
            d.position(0)
            val a = ByteArray(d.remaining())
            d.get(a)
            out.write(a)
        }
        return out.toByteArray()
    }

    private companion object {
        val SOL = TileId(14, 8023, 6177)
        val NIJAR = TileId(14, 8091, 6379)
    }
}
