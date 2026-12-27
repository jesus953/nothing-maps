package com.nothingmaps.map.data

import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TileSlicerTest {
    private fun real(name: String): ByteArray = File("../map-engine/src/test/resources/teselas/$name").readBytes()

    // ---- Tesela inventada, escrita a mano con el mismo escritor que usa el troceador ----

    private fun zz(v: Int): Long = ((v shl 1) xor (v shr 31)).toLong() and 0xFFFFFFFFL

    private fun str(s: String): ByteArray = s.toByteArray(Charsets.UTF_8)

    private fun stringValue(s: String): ByteArray {
        val o = TileSlicer.Out()
        o.key(1, 2); o.varint(str(s).size.toLong()); o.bytes(str(s))
        return o.toByteArray()
    }

    /** geometry = lista de trozos; type 1 punto, 2 línea, 3 polígono (anillos sin repetir el primero). */
    private fun feature(type: Int, tags: IntArray, parts: List<IntArray>): ByteArray {
        val g = TileSlicer.Out()
        var cx = 0
        var cy = 0
        for (p in parts) {
            g.varint((1 shl 3 or 1).toLong())
            g.varint(zz(p[0] - cx)); g.varint(zz(p[1] - cy)); cx = p[0]; cy = p[1]
            val n = p.size / 2
            if (n > 1) {
                g.varint(((n - 1) shl 3 or 2).toLong())
                for (i in 1 until n) { g.varint(zz(p[2 * i] - cx)); g.varint(zz(p[2 * i + 1] - cy)); cx = p[2 * i]; cy = p[2 * i + 1] }
            }
            if (type == 3) g.varint((1 shl 3 or 7).toLong())
        }
        val t = TileSlicer.Out()
        for (v in tags) t.varint(v.toLong())
        val f = TileSlicer.Out()
        f.key(2, 2); f.varint(t.size.toLong()); f.bytes(t)
        f.key(3, 0); f.varint(type.toLong())
        f.key(4, 2); f.varint(g.size.toLong()); f.bytes(g)
        return f.toByteArray()
    }

    private fun tile(features: List<ByteArray>, keys: List<String>, values: List<String>): ByteArray {
        val l = TileSlicer.Out()
        l.key(15, 0); l.varint(2)
        l.key(1, 2); l.varint(4); l.bytes(str("capa"))
        for (f in features) { l.key(2, 2); l.varint(f.size.toLong()); l.bytes(f) }
        for (k in keys) { l.key(3, 2); l.varint(str(k).size.toLong()); l.bytes(str(k)) }
        for (v in values) { val b = stringValue(v); l.key(4, 2); l.varint(b.size.toLong()); l.bytes(b) }
        l.key(5, 0); l.varint(4096)
        val t = TileSlicer.Out()
        t.key(3, 2); t.varint(l.size.toLong()); t.bytes(l)
        return t.toByteArray()
    }

    private val sample: ByteArray = tile(
        features = listOf(
            feature(1, intArrayOf(0, 0), listOf(intArrayOf(1000, 1000))),                           // punto «bar»
            feature(1, intArrayOf(0, 1), listOf(intArrayOf(3000, 3000))),                           // punto «metro»
            feature(2, intArrayOf(0, 2), listOf(intArrayOf(100, 2048, 4000, 2048))),                // calle de lado a lado
            feature(3, intArrayOf(0, 3), listOf(                                                    // manzana con patio
                intArrayOf(1000, 1000, 3000, 1000, 3000, 3000, 1000, 3000),
                intArrayOf(1800, 1800, 1800, 2200, 2200, 2200, 2200, 1800),
            )),
        ),
        keys = listOf("name"),
        values = listOf("bar", "metro", "calle", "manzana"),
    )

    private fun child(dz: Int, cx: Int, cy: Int, buffer: Int = TileSlicer.DEFAULT_BUFFER): VectorLayer? =
        MvtDecoder.decode(TileSlicer.slice(TileSlicer.parse(sample), dz, cx, cy, buffer)).layer("capa")

    private fun VectorLayer.named(n: String) = features.filter { it.str("name") == n }

    @Test
    fun `cada punto cae en su hija con sus propiedades`() {
        val nw = assertNotNull(child(1, 0, 0))
        val bar = nw.named("bar").single()
        assertEquals(GeomType.POINT, bar.type)
        assertEquals(listOf(2000f, 2000f), bar.parts.single().toList())
        assertTrue(nw.named("metro").isEmpty())

        val se = assertNotNull(child(1, 1, 1))
        assertEquals(listOf(1904f, 1904f), se.named("metro").single().parts.single().toList()) // 3000·2 − 4096
        assertTrue(se.named("bar").isEmpty())
    }

    @Test
    fun `la calle se corta en el margen de cada hija`() {
        val nw = assertNotNull(child(1, 0, 0)).named("calle").single()
        assertEquals(listOf(200f, 4096f, 4224f, 4096f), nw.parts.single().toList())
        val ne = assertNotNull(child(1, 1, 0)).named("calle").single()
        assertEquals(listOf(-128f, 4096f, 3904f, 4096f), ne.parts.single().toList())
        // Sin margen, una calle que pasa justo por el borde sigue saliendo en las dos filas.
        assertEquals(1, assertNotNull(child(1, 0, 1, buffer = 0)).named("calle").size)
    }

    @Test
    fun `el poligono se recorta con su hueco y conserva la orientacion`() {
        val block = assertNotNull(child(1, 0, 0, buffer = 0)).named("manzana").single()
        val polys = block.polygons()
        assertEquals(1, polys.size)
        val (outer, hole) = polys.single()
        // Exterior: de 2000 a 4096 (la mitad que cae en esta hija); hueco: de 3600 a 4096.
        assertEquals(2096.0 * 2096.0, VectorFeature.signedArea(outer), 1e-6)
        assertEquals(-496.0 * 496.0, VectorFeature.signedArea(hole), 1e-6)
    }

    @Test
    fun `solo viajan las claves y valores que usa la hija`() {
        val bytes = TileSlicer.slice(TileSlicer.parse(sample), 2, 0, 0)
        val layer = assertNotNull(MvtDecoder.decode(bytes).layer("capa"))
        // En el cuarto de arriba a la izquierda (0..1024 de la madre) solo entra la esquina de la manzana y el bar.
        assertEquals(setOf("bar", "manzana"), layer.features.mapNotNull { it.str("name") }.toSet())
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue("metro" !in text && "calle" !in text)
    }

    @Test
    fun `un trozo sin nada da una tesela vacia`() {
        val onlyPoint = tile(listOf(feature(1, intArrayOf(0, 0), listOf(intArrayOf(10, 10)))), listOf("name"), listOf("bar"))
        assertEquals(0, TileSlicer.slice(TileSlicer.parse(onlyPoint), 2, 3, 3).size)
        assertNull(MvtDecoder.decode(TileSlicer.slice(TileSlicer.parse(onlyPoint), 2, 3, 3)).layer("capa"))
    }

    // ---- Teselas reales: el centro de Madrid (609 KB comprimida) y un pueblo ----

    private fun lineLength(f: VectorFeature): Double {
        var sum = 0.0
        for (p in f.parts) for (i in 1 until p.size / 2) sum += hypot((p[2 * i] - p[2 * i - 2]).toDouble(), (p[2 * i + 1] - p[2 * i - 1]).toDouble())
        return sum
    }

    private fun polyArea(f: VectorFeature): Double = f.parts.sumOf { VectorFeature.signedArea(it) }

    @Test
    fun `tesela real - todo cae dentro del margen y las hijas son mucho mas ligeras`() {
        val raw = real("madrid-sol_14_8023_6177.pbf.gz")
        val parent = TileSlicer.parse(raw)
        val parentSize = java.util.zip.GZIPInputStream(raw.inputStream()).use { it.readBytes() }.size
        for (dz in 1..3) {
            val n = 1 shl dz
            var total = 0
            var biggest = 0
            for (cy in 0 until n) for (cx in 0 until n) {
                val bytes = TileSlicer.slice(parent, dz, cx, cy)
                total += bytes.size
                biggest = maxOf(biggest, bytes.size)
                val lo = -TileSlicer.DEFAULT_BUFFER.toFloat()
                val hi = 4096f + TileSlicer.DEFAULT_BUFFER
                for (layer in MvtDecoder.decode(bytes).layers.values) for (f in layer.features) for (p in f.parts) for (v in p) {
                    assertTrue(v in lo..hi, "coordenada fuera del margen: $v en ${layer.name} (dz=$dz, $cx,$cy)")
                }
            }
            // La hija más pesada tiene que ser una fracción de la madre: ese es todo el sentido del troceado.
            assertTrue(biggest < parentSize / (if (dz == 1) 2 else n), "dz=$dz: hija de $biggest bytes, madre de $parentSize")
            println("dz=$dz: madre $parentSize B; hijas: total $total B, la mayor $biggest B")
        }
    }

    @Test
    fun `tesela real - no se pierde ni se duplica ningun punto`() {
        for (name in listOf("madrid-sol_14_8023_6177.pbf.gz", "nijar_14_8091_6379.pbf.gz")) {
            val raw = real(name)
            val parent = TileSlicer.parse(raw)
            val whole = MvtDecoder.decode(raw)
            for (dz in 1..3) {
                val n = 1 shl dz
                val seen = HashMap<String, Int>()
                for (cy in 0 until n) for (cx in 0 until n) {
                    for (layer in MvtDecoder.decode(TileSlicer.slice(parent, dz, cx, cy, buffer = 0)).layers.values) {
                        for (f in layer.features) if (f.type == GeomType.POINT) for (p in f.parts) {
                            // Con margen 0 los puntos del borde derecho/inferior salen en dos hijas: se cuenta el interior.
                            if (p[0] < 4096f && p[1] < 4096f) seen.merge("${layer.name}|${f.str("name")}|${f.str("class")}", 1, Int::plus)
                        }
                    }
                }
                val expected = HashMap<String, Int>()
                for (layer in whole.layers.values) for (f in layer.features) if (f.type == GeomType.POINT) for (p in f.parts) {
                    if (p[0] >= 0f && p[0] < 4096f && p[1] >= 0f && p[1] < 4096f) expected.merge("${layer.name}|${f.str("name")}|${f.str("class")}", 1, Int::plus)
                }
                assertEquals(expected, seen, "$name dz=$dz")
            }
        }
    }

    @Test
    fun `tesela real - calles y edificios miden lo mismo se trocee en 4 o en 64`() {
        val raw = real("madrid-sol_14_8023_6177.pbf.gz")
        val parent = TileSlicer.parse(raw)
        fun totals(dz: Int): Pair<Double, Double> {
            val n = 1 shl dz
            var length = 0.0
            var area = 0.0
            for (cy in 0 until n) for (cx in 0 until n) {
                val t = MvtDecoder.decode(TileSlicer.slice(parent, dz, cx, cy, buffer = 0))
                t.layer("transportation")?.features?.forEach { if (it.type == GeomType.LINE) length += lineLength(it) }
                t.layer("building")?.features?.forEach { if (it.type == GeomType.POLYGON) area += polyArea(it) }
            }
            return length / n to area / (n.toDouble() * n)
        }
        val (len1, area1) = totals(1)
        val (len3, area3) = totals(3)
        assertTrue(len1 > 100_000.0 && area1 > 1_000_000.0, "la tesela de Sol debería traer muchas calles y edificios")
        assertTrue(abs(len1 - len3) / len1 < 0.005, "longitud de calles: $len1 frente a $len3")
        assertTrue(abs(area1 - area3) / area1 < 0.005, "superficie de edificios: $area1 frente a $area3")
    }
}
