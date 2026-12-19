package com.nothingmaps.map.data

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MvtAndEarcutTest {
    private fun fixture(name: String): ByteArray = File("../testdata/mvt/$name").readBytes()

    private fun triArea(rings: List<FloatArray>, idx: IntArray): Double {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        for (r in rings) for (i in 0 until r.size / 2) { xs.add(r[i * 2]); ys.add(r[i * 2 + 1]) }
        var sum = 0.0
        for (t in idx.indices step 3) {
            val a = idx[t]; val b = idx[t + 1]; val c = idx[t + 2]
            sum += abs((xs[b] - xs[a]).toDouble() * (ys[c] - ys[a]) - (xs[c] - xs[a]).toDouble() * (ys[b] - ys[a])) / 2
        }
        return sum
    }

    @Test
    fun `cuadrado con hueco`() {
        val outer = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        val hole = floatArrayOf(4f, 4f, 4f, 6f, 6f, 6f, 6f, 4f)
        val idx = Earcut.triangulate(listOf(outer, hole))
        assertEquals(96.0, triArea(listOf(outer, hole), idx), 1e-6)
    }

    @Test
    fun `poligono concavo en L`() {
        val l = floatArrayOf(0f, 0f, 4f, 0f, 4f, 1f, 1f, 1f, 1f, 4f, 0f, 4f)
        val idx = Earcut.triangulate(listOf(l))
        assertEquals(4 * 3, idx.size)
        assertEquals(7.0, triArea(listOf(l), idx), 1e-6)
    }

    @Test
    fun `tesela real de Olmar - capas y propiedades`() {
        val tile = MvtDecoder.decode(fixture("olmar-14-8105-6368.pbf"))
        val roads = assertNotNull(tile.layer("transportation"))
        assertEquals(4096, roads.extent)
        assertTrue(roads.features.isNotEmpty())
        assertTrue(roads.features.any { it.type == GeomType.LINE && it.str("class") != null })
        val buildings = assertNotNull(tile.layer("building"))
        println("CAPAS " + tile.layers.map { it.key + "=" + it.value.features.size })
        assertTrue(buildings.features.count { it.type == GeomType.POLYGON } > 0, "hay edificios")
        assertTrue(buildings.features.any { it.num("render_height") != null })
    }

    @Test
    fun `filtro de capas`() {
        val tile = MvtDecoder.decode(fixture("nira-14-8107-6363.pbf"), setOf("water", "building"))
        assertTrue(tile.layers.keys.all { it == "water" || it == "building" })
        assertNotNull(tile.layer("building"))
    }

    @Test
    fun `triangular todos los poligonos reales conserva el area`() {
        for (name in listOf("olmar-14-8105-6368.pbf", "nira-14-8107-6363.pbf")) {
            val tile = MvtDecoder.decode(fixture(name))
            var polys = 0
            var bad = 0
            for (layer in tile.layers.values) for (f in layer.features) for (rings in f.polygons()) {
                val expected = rings.sumOf { VectorFeature.signedArea(it) } // los huecos restan (área negativa)
                if (expected < 4.0) continue
                polys++
                val got = triArea(rings, Earcut.triangulate(rings))
                if (abs(got - expected) > expected * 0.01 + 2.0) bad++
            }
            assertTrue(polys > 100, "$name: $polys polígonos")
            // Los datos de OSM traen algún anillo que se pisa a sí mismo: se tolera un 1 % de polígonos raros.
            assertTrue(bad <= polys / 100, "$name: $bad de $polys polígonos con área distinta")
        }
    }

    @Test
    fun `plantilla del TileJSON`() {
        val json = """{"tilejson":"3.0.0","tiles":["https:\/\/tiles.example\/planet\/v1\/{z}\/{x}\/{y}.pbf"],"maxzoom":14}"""
        assertEquals("https://tiles.example/planet/v1/{z}/{x}/{y}.pbf", TileStore.parseTemplate(json))
    }

    @Test
    fun `mercator ida y vuelta`() {
        val y = Mercator.yOfLat(37.1524)
        assertEquals(37.1524, Mercator.latOfY(y), 1e-9)
        assertEquals(-1.8945, Mercator.lonOfX(Mercator.xOfLon(-1.8945)), 1e-9)
        assertEquals(TileId(13, 4052, 3184), TileId(14, 8105, 6368).ancestor(1))
    }
}
