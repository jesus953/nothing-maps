package com.nothingmaps.map.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/**
 * Trocea una tesela vectorial (MVT) en sus teselas hijas.
 *
 * Por qué existe: las teselas de OpenFreeMap acaban en z14, y una tesela z14 del centro de una ciudad pesa
 * 400–700 KB sin comprimir (decenas de miles de edificios, calles y negocios). MapLibre, a partir de z15,
 * «estira» esa misma tesela: para pintar una sola calle a z18 lee, coloca y dibuja el barrio entero, y lo
 * repite en cada nivel de zoom. Aquí se corta la tesela z14 en trozos z15–z17, cada uno con solo lo que cae
 * dentro (más un margen), y a MapLibre se le sirven como si el servidor llegara hasta z17.
 *
 * No se pierde ni se inventa nada: mismas capas, mismas propiedades, misma geometría (recortada al trozo).
 * Kotlin puro, sin Android, para poder probarlo en la JVM.
 */
object TileSlicer {

    /** Margen alrededor del trozo, en unidades de la hija (extent 4096): 128 = 16 px a z17. */
    const val DEFAULT_BUFFER = 128

    private const val CMD_MOVE = 1
    private const val CMD_LINE = 2
    private const val CMD_CLOSE = 7

    /** Una tesela ya leída, lista para cortarla tantas veces como haga falta. Inmutable: vale entre hilos. */
    class Parsed internal constructor(internal val layers: List<PLayer>) {
        val featureCount: Int get() = layers.sumOf { it.features.size }
    }

    internal class PLayer(
        val name: ByteArray,
        val version: Int,
        val extent: Int,
        /** Cada clave/valor tal cual venía (los bytes del campo, sin la cabecera), para copiarlos sin tocarlos. */
        val keys: List<ByteArray>,
        val values: List<ByteArray>,
        val features: List<PFeature>,
    )

    internal class PFeature(
        val id: Long,
        val hasId: Boolean,
        val type: Int,
        val tags: IntArray,
        /** Trozos en unidades de la tesela madre: [x0, y0, x1, y1, …]. Anillos sin repetir el primer punto. */
        val parts: Array<IntArray>,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int,
    )

    /** Lee una tesela (comprimida con gzip o no). */
    fun parse(bytes: ByteArray): Parsed {
        val raw = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        } else {
            bytes
        }
        val layers = ArrayList<PLayer>()
        val pbf = Pbf(raw)
        while (pbf.next()) {
            if (pbf.tag == 3 && pbf.wireType == 2) layers.add(parseLayer(raw, pbf.sub())) else pbf.skip()
        }
        return Parsed(layers)
    }

    private fun parseLayer(raw: ByteArray, p: Pbf): PLayer {
        var name = ByteArray(0)
        var version = 1
        var extent = 4096
        val keys = ArrayList<ByteArray>()
        val values = ArrayList<ByteArray>()
        val features = ArrayList<PFeature>()
        while (p.next()) {
            when {
                p.tag == 1 && p.wireType == 2 -> name = bytesOf(raw, p)
                p.tag == 2 && p.wireType == 2 -> parseFeature(p.sub())?.let(features::add)
                p.tag == 3 && p.wireType == 2 -> keys.add(bytesOf(raw, p))
                p.tag == 4 && p.wireType == 2 -> values.add(bytesOf(raw, p))
                p.tag == 5 && p.wireType == 0 -> extent = p.varint().toInt()
                p.tag == 15 && p.wireType == 0 -> version = p.varint().toInt()
                else -> p.skip()
            }
        }
        return PLayer(name, version, extent, keys, values, features)
    }

    /** Los bytes de un campo de longitud delimitada, sin interpretarlos. */
    private fun bytesOf(raw: ByteArray, p: Pbf): ByteArray {
        val sub = p.sub()
        return raw.copyOfRange(sub.pos, p.pos)
    }

    private fun parseFeature(p: Pbf): PFeature? {
        var id = 0L
        var hasId = false
        var type = 0
        var tags = IntArray(0)
        var geom: Pbf? = null
        while (p.next()) {
            when {
                p.tag == 1 && p.wireType == 0 -> { id = p.varint(); hasId = true }
                p.tag == 2 && p.wireType == 2 -> {
                    val s = p.sub()
                    val list = IntList()
                    while (s.hasMore()) list.add(s.varint().toInt())
                    tags = list.toArray()
                }
                p.tag == 3 && p.wireType == 0 -> type = p.varint().toInt()
                p.tag == 4 && p.wireType == 2 -> geom = p.sub()
                else -> p.skip()
            }
        }
        val g = geom ?: return null
        if (type !in 1..3) return null
        val parts = ArrayList<IntArray>()
        var cur = IntList()
        var x = 0
        var y = 0
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        fun flush() {
            if (cur.size >= 2) parts.add(cur.toArray())
            cur = IntList()
        }
        while (g.hasMore()) {
            val cmdInt = g.varint().toInt()
            val cmd = cmdInt and 7
            val count = cmdInt ushr 3
            when (cmd) {
                CMD_MOVE, CMD_LINE -> repeat(count) {
                    if (cmd == CMD_MOVE) flush()
                    x += decodeZigzag(g.varint())
                    y += decodeZigzag(g.varint())
                    cur.add(x); cur.add(y)
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                CMD_CLOSE -> Unit // el anillo se cierra solo: no se repite el primer punto
                else -> return null
            }
        }
        flush()
        if (parts.isEmpty()) return null
        return PFeature(id, hasId, type, tags, parts.toTypedArray(), minX, minY, maxX, maxY)
    }

    /**
     * La hija ([dz] niveles por debajo, en la columna [cx] y fila [cy] dentro de la madre, de 0 a 2^dz − 1).
     * Devuelve la tesela en MVT sin comprimir; vacío si en ese trozo no hay nada.
     */
    fun slice(parent: Parsed, dz: Int, cx: Int, cy: Int, buffer: Int = DEFAULT_BUFFER): ByteArray {
        require(dz in 1..8) { "dz fuera de rango: $dz" }
        val n = 1 shl dz
        require(cx in 0 until n && cy in 0 until n) { "hija fuera de la madre: $cx,$cy" }
        val out = Out()
        for (layer in parent.layers) {
            val body = sliceLayer(layer, dz, cx, cy, buffer) ?: continue
            out.key(3, 2); out.varint(body.size.toLong()); out.bytes(body)
        }
        return out.toByteArray()
    }

    private fun sliceLayer(layer: PLayer, dz: Int, cx: Int, cy: Int, buffer: Int): ByteArray? {
        val scale = 1 shl dz
        val extent = layer.extent
        // Origen de la hija en unidades de la madre, ya multiplicado por la escala (para trabajar con enteros).
        val offX = cx.toLong() * extent
        val offY = cy.toLong() * extent
        // Ventana de recorte en unidades de la hija.
        val lo = -buffer
        val hi = extent + buffer
        // La misma ventana en unidades de la madre, hacia fuera, para descartar por caja sin hacer cuentas.
        val pMinX = Math.floorDiv(offX + lo, scale.toLong()).toInt()
        val pMinY = Math.floorDiv(offY + lo, scale.toLong()).toInt()
        val pMaxX = Math.floorDiv(offX + hi + scale - 1, scale.toLong()).toInt()
        val pMaxY = Math.floorDiv(offY + hi + scale - 1, scale.toLong()).toInt()

        val keyMap = IntArray(layer.keys.size) { -1 }
        val valueMap = IntArray(layer.values.size) { -1 }
        val keyOrder = IntList()
        val valueOrder = IntList()
        val features = Out()
        var any = false
        val geom = Out()
        val feat = Out()
        val tagsOut = Out()
        val clipper = Clipper(lo, hi)

        for (f in layer.features) {
            if (f.maxX < pMinX || f.minX > pMaxX || f.maxY < pMinY || f.minY > pMaxY) continue
            geom.reset()
            val cursor = IntArray(2)
            var wrote = false
            when (f.type) {
                1 -> {
                    // Puntos: los que caen dentro de la ventana, en un solo MoveTo.
                    val pts = IntList()
                    for (part in f.parts) {
                        var i = 0
                        while (i + 1 < part.size) {
                            val x = (part[i].toLong() * scale - offX).toInt()
                            val y = (part[i + 1].toLong() * scale - offY).toInt()
                            if (x in lo..hi && y in lo..hi) { pts.add(x); pts.add(y) }
                            i += 2
                        }
                    }
                    if (pts.size > 0) {
                        geom.varint(((pts.size / 2) shl 3 or CMD_MOVE).toLong())
                        var i = 0
                        while (i < pts.size) { delta(geom, cursor, pts[i], pts[i + 1]); i += 2 }
                        wrote = true
                    }
                }
                2 -> for (part in f.parts) {
                    val inside = allInside(part, scale, offX, offY, lo, hi)
                    if (inside) {
                        if (part.size >= 4) { writeLine(geom, cursor, part, scale, offX, offY); wrote = true }
                    } else {
                        clipper.line(part, scale, offX, offY) { piece, len ->
                            if (len >= 4) { writeLine(geom, cursor, piece, len); wrote = true }
                        }
                    }
                }
                3 -> {
                    // Un hueco solo vale si su anillo exterior ha sobrevivido al recorte.
                    var exteriorKept = false
                    var first = true
                    for (part in f.parts) {
                        val exterior = first || ringArea(part, part.size) > 0
                        first = false
                        if (!exterior && !exteriorKept) continue
                        val ring: IntArray
                        val len: Int
                        if (allInside(part, scale, offX, offY, lo, hi)) {
                            ring = IntArray(part.size)
                            var i = 0
                            while (i + 1 < part.size) {
                                ring[i] = (part[i].toLong() * scale - offX).toInt()
                                ring[i + 1] = (part[i + 1].toLong() * scale - offY).toInt()
                                i += 2
                            }
                            len = part.size
                        } else {
                            ring = clipper.ring(part, scale, offX, offY)
                            len = clipper.ringLen
                        }
                        val ok = len >= 6 && ringArea(ring, len) != 0L
                        if (exterior) exteriorKept = ok
                        if (ok) { writeRing(geom, cursor, ring, len); wrote = true }
                    }
                }
            }
            if (!wrote) continue

            tagsOut.reset()
            var i = 0
            while (i + 1 < f.tags.size) {
                val k = f.tags[i]
                val v = f.tags[i + 1]
                i += 2
                if (k !in keyMap.indices || v !in valueMap.indices) continue
                if (keyMap[k] < 0) { keyMap[k] = keyOrder.size; keyOrder.add(k) }
                if (valueMap[v] < 0) { valueMap[v] = valueOrder.size; valueOrder.add(v) }
                tagsOut.varint(keyMap[k].toLong())
                tagsOut.varint(valueMap[v].toLong())
            }
            feat.reset()
            if (f.hasId) { feat.key(1, 0); feat.varint(f.id) }
            if (tagsOut.size > 0) { feat.key(2, 2); feat.varint(tagsOut.size.toLong()); feat.bytes(tagsOut) }
            feat.key(3, 0); feat.varint(f.type.toLong())
            feat.key(4, 2); feat.varint(geom.size.toLong()); feat.bytes(geom)
            features.key(2, 2); features.varint(feat.size.toLong()); features.bytes(feat)
            any = true
        }
        if (!any) return null

        val out = Out()
        out.key(15, 0); out.varint(layer.version.toLong())
        out.key(1, 2); out.varint(layer.name.size.toLong()); out.bytes(layer.name)
        out.bytes(features)
        for (j in 0 until keyOrder.size) {
            val k = layer.keys[keyOrder[j]]
            out.key(3, 2); out.varint(k.size.toLong()); out.bytes(k)
        }
        for (j in 0 until valueOrder.size) {
            val v = layer.values[valueOrder[j]]
            out.key(4, 2); out.varint(v.size.toLong()); out.bytes(v)
        }
        out.key(5, 0); out.varint(extent.toLong())
        return out.toByteArray()
    }

    private fun allInside(part: IntArray, scale: Int, offX: Long, offY: Long, lo: Int, hi: Int): Boolean {
        var i = 0
        while (i + 1 < part.size) {
            val x = part[i].toLong() * scale - offX
            val y = part[i + 1].toLong() * scale - offY
            if (x < lo || x > hi || y < lo || y > hi) return false
            i += 2
        }
        return true
    }

    private fun writeLine(geom: Out, cursor: IntArray, part: IntArray, scale: Int, offX: Long, offY: Long) {
        val n = part.size / 2
        geom.varint((1 shl 3 or CMD_MOVE).toLong())
        delta(geom, cursor, (part[0].toLong() * scale - offX).toInt(), (part[1].toLong() * scale - offY).toInt())
        geom.varint(((n - 1) shl 3 or CMD_LINE).toLong())
        var i = 2
        while (i + 1 < part.size) {
            delta(geom, cursor, (part[i].toLong() * scale - offX).toInt(), (part[i + 1].toLong() * scale - offY).toInt())
            i += 2
        }
    }

    /** Línea ya en unidades de la hija. */
    private fun writeLine(geom: Out, cursor: IntArray, pts: IntArray, len: Int) {
        val n = len / 2
        geom.varint((1 shl 3 or CMD_MOVE).toLong())
        delta(geom, cursor, pts[0], pts[1])
        geom.varint(((n - 1) shl 3 or CMD_LINE).toLong())
        var i = 2
        while (i + 1 < len) { delta(geom, cursor, pts[i], pts[i + 1]); i += 2 }
    }

    /** Anillo ya en unidades de la hija, sin repetir el primer punto. */
    private fun writeRing(geom: Out, cursor: IntArray, pts: IntArray, len: Int) {
        val n = len / 2
        geom.varint((1 shl 3 or CMD_MOVE).toLong())
        delta(geom, cursor, pts[0], pts[1])
        geom.varint(((n - 1) shl 3 or CMD_LINE).toLong())
        var i = 2
        while (i + 1 < len) { delta(geom, cursor, pts[i], pts[i + 1]); i += 2 }
        geom.varint((1 shl 3 or CMD_CLOSE).toLong())
    }

    private fun delta(geom: Out, cursor: IntArray, x: Int, y: Int) {
        geom.varint(encodeZigzag(x - cursor[0]))
        geom.varint(encodeZigzag(y - cursor[1]))
        cursor[0] = x
        cursor[1] = y
    }

    /**
     * Dos veces el área con signo de los `len` primeros valores, como la define MVT (Y hacia abajo):
     * positiva en los anillos exteriores, negativa en los huecos.
     */
    internal fun ringArea(r: IntArray, len: Int): Long {
        var sum = 0L
        val n = len / 2
        for (i in 0 until n) {
            val j = if (i + 1 == n) 0 else i + 1
            sum += r[2 * i].toLong() * r[2 * j + 1] - r[2 * j].toLong() * r[2 * i + 1]
        }
        return sum
    }

    private fun decodeZigzag(v: Long): Int = ((v ushr 1) xor -(v and 1)).toInt()

    private fun encodeZigzag(v: Int): Long = ((v shl 1) xor (v shr 31)).toLong() and 0xFFFFFFFFL

    /**
     * Recorte contra la ventana cuadrada [lo, hi]². Reutiliza sus búferes: no vale entre hilos (cada corte
     * crea el suyo).
     */
    private class Clipper(private val lo: Int, private val hi: Int) {
        private var a = LongArray(64)
        private var b = LongArray(64)
        private var outInts = IntArray(64)
        var ringLen = 0
            private set

        /** Anillo recortado (Sutherland–Hodgman), en unidades de la hija; su longitud queda en [ringLen]. */
        fun ring(part: IntArray, scale: Int, offX: Long, offY: Long): IntArray {
            var n = part.size
            if (a.size < n * 2 + 16) { a = LongArray(n * 2 + 16); b = LongArray(n * 2 + 16) }
            var i = 0
            while (i + 1 < n) {
                a[i] = part[i].toLong() * scale - offX
                a[i + 1] = part[i + 1].toLong() * scale - offY
                i += 2
            }
            // Cuatro pasadas: izquierda, derecha, arriba, abajo.
            for (edge in 0 until 4) {
                n = clipEdge(a, n, b, edge)
                val t = a; a = b; b = t
                if (n < 6) break
            }
            // Quita puntos repetidos seguidos (los crea el redondeo en el borde).
            if (outInts.size < n) outInts = IntArray(n + 16)
            var m = 0
            i = 0
            while (i + 1 < n) {
                val x = a[i].toInt()
                val y = a[i + 1].toInt()
                if (m < 2 || outInts[m - 2] != x || outInts[m - 1] != y) { outInts[m] = x; outInts[m + 1] = y; m += 2 }
                i += 2
            }
            if (m >= 4 && outInts[0] == outInts[m - 2] && outInts[1] == outInts[m - 1]) m -= 2
            ringLen = m
            return outInts
        }

        private fun clipEdge(src: LongArray, n: Int, dstIn: LongArray, edge: Int): Int {
            var dst = dstIn
            if (dst.size < n * 2 + 16) { dst = LongArray(n * 2 + 16); b = dst }
            var m = 0
            if (n < 2) return 0
            var px = src[n - 2]
            var py = src[n - 1]
            var pIn = inside(px, py, edge)
            var i = 0
            while (i + 1 < n) {
                val x = src[i]
                val y = src[i + 1]
                val qIn = inside(x, y, edge)
                if (qIn != pIn) {
                    // Cruce con el borde.
                    when (edge) {
                        0, 1 -> {
                            val ex = if (edge == 0) lo.toLong() else hi.toLong()
                            dst[m] = ex
                            dst[m + 1] = py + Math.round((y - py).toDouble() * (ex - px).toDouble() / (x - px).toDouble())
                        }
                        else -> {
                            val ey = if (edge == 2) lo.toLong() else hi.toLong()
                            dst[m] = px + Math.round((x - px).toDouble() * (ey - py).toDouble() / (y - py).toDouble())
                            dst[m + 1] = ey
                        }
                    }
                    m += 2
                }
                if (qIn) { dst[m] = x; dst[m + 1] = y; m += 2 }
                px = x; py = y; pIn = qIn
                i += 2
            }
            return m
        }

        private fun inside(x: Long, y: Long, edge: Int): Boolean = when (edge) {
            0 -> x >= lo
            1 -> x <= hi
            2 -> y >= lo
            else -> y <= hi
        }

        /** Línea recortada: llama a [emit] con cada trozo que queda dentro (búfer reutilizado, y su longitud). */
        inline fun line(part: IntArray, scale: Int, offX: Long, offY: Long, emit: (IntArray, Int) -> Unit) {
            val n = part.size
            if (outInts.size < n * 2 + 16) outInts = IntArray(n * 2 + 16)
            var m = 0
            if (n < 4) return
            var x0 = part[0].toLong() * scale - offX
            var y0 = part[1].toLong() * scale - offY
            var i = 2
            while (i + 1 < n) {
                val x1 = part[i].toLong() * scale - offX
                val y1 = part[i + 1].toLong() * scale - offY
                // Liang–Barsky sobre el segmento (x0,y0)→(x1,y1).
                var t0 = 0.0
                var t1 = 1.0
                val dx = (x1 - x0).toDouble()
                val dy = (y1 - y0).toDouble()
                var visible = true
                for (edge in 0 until 4) {
                    val p: Double
                    val q: Double
                    when (edge) {
                        0 -> { p = -dx; q = (x0 - lo).toDouble() }
                        1 -> { p = dx; q = (hi - x0).toDouble() }
                        2 -> { p = -dy; q = (y0 - lo).toDouble() }
                        else -> { p = dy; q = (hi - y0).toDouble() }
                    }
                    if (p == 0.0) {
                        if (q < 0) { visible = false; break }
                    } else {
                        val r = q / p
                        if (p < 0) { if (r > t1) { visible = false; break } else if (r > t0) t0 = r }
                        else { if (r < t0) { visible = false; break } else if (r < t1) t1 = r }
                    }
                }
                if (visible) {
                    val ax = if (t0 > 0.0) Math.round(x0 + t0 * dx).toInt() else x0.toInt()
                    val ay = if (t0 > 0.0) Math.round(y0 + t0 * dy).toInt() else y0.toInt()
                    val bx = if (t1 < 1.0) Math.round(x0 + t1 * dx).toInt() else x1.toInt()
                    val by = if (t1 < 1.0) Math.round(y0 + t1 * dy).toInt() else y1.toInt()
                    if (m == 0) { outInts[0] = ax; outInts[1] = ay; m = 2 }
                    if (outInts[m - 2] != bx || outInts[m - 1] != by) { outInts[m] = bx; outInts[m + 1] = by; m += 2 }
                    // Si el segmento sale de la ventana, el trozo acaba aquí.
                    if (t1 < 1.0) { emit(outInts, m); m = 0 }
                } else if (m > 0) {
                    emit(outInts, m); m = 0
                }
                x0 = x1; y0 = y1
                i += 2
            }
            if (m > 0) emit(outInts, m)
        }
    }

    /** Lista de enteros sin cajas. */
    internal class IntList(capacity: Int = 16) {
        private var data = IntArray(capacity)
        var size = 0
            private set

        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }

        operator fun get(i: Int): Int = data[i]

        fun toArray(): IntArray = data.copyOf(size)
    }

    /** Escritor mínimo de Protocol Buffers. */
    internal class Out(capacity: Int = 256) {
        private var buf = ByteArray(capacity)
        var size = 0
            private set

        fun reset() { size = 0 }

        fun key(field: Int, wireType: Int) = varint(((field shl 3) or wireType).toLong())

        fun varint(value: Long) {
            var v = value
            ensure(10)
            while (v and 0x7FL.inv() != 0L) {
                buf[size++] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            buf[size++] = v.toByte()
        }

        fun bytes(b: ByteArray) {
            ensure(b.size)
            System.arraycopy(b, 0, buf, size, b.size)
            size += b.size
        }

        fun bytes(o: Out) {
            ensure(o.size)
            System.arraycopy(o.buf, 0, buf, size, o.size)
            size += o.size
        }

        fun toByteArray(): ByteArray = buf.copyOf(size)

        private fun ensure(n: Int) {
            if (size + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, size + n))
        }
    }
}
