package com.nothingmaps.map.data

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

enum class GeomType { UNKNOWN, POINT, LINE, POLYGON }

/**
 * Un elemento de una capa. [parts] son sus trozos en unidades de tesela (0..[VectorLayer.extent], con margen fuera),
 * cada uno como [x0, y0, x1, y1, …] con Y hacia el sur:
 * - POINT: un trozo por punto;
 * - LINE: un trozo por línea;
 * - POLYGON: un trozo por anillo, SIN repetir el primer vértice al final. Usa [polygons] para agruparlos.
 */
class VectorFeature internal constructor(
    val type: GeomType,
    val parts: List<FloatArray>,
    private val tags: IntArray,
    private val layer: VectorLayer,
) {
    /** Valor de la propiedad [key] (String, Double, Long o Boolean) o null. */
    fun prop(key: String): Any? {
        val k = layer.keyIndex[key] ?: return null
        var i = 0
        while (i + 1 < tags.size) {
            if (tags[i] == k) return layer.values.getOrNull(tags[i + 1])
            i += 2
        }
        return null
    }

    fun str(key: String): String? = prop(key) as? String

    fun num(key: String): Double? = when (val v = prop(key)) {
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull()
        else -> null
    }

    /**
     * Agrupa los anillos en polígonos: cada lista empieza por el anillo exterior y sigue con sus huecos.
     * En MVT (Y hacia abajo) el exterior tiene área con signo positiva y los huecos negativa.
     */
    fun polygons(): List<List<FloatArray>> {
        if (type != GeomType.POLYGON) return emptyList()
        val out = ArrayList<MutableList<FloatArray>>()
        for (ring in parts) {
            if (ring.size < 6) continue
            val a = signedArea(ring)
            if (a == 0.0) continue
            if (a > 0 || out.isEmpty()) out.add(mutableListOf(ring)) else out.last().add(ring)
        }
        return out
    }

    companion object {
        /** Área con signo (fórmula del cordón) tal como la define la especificación de MVT. */
        fun signedArea(ring: FloatArray): Double {
            var sum = 0.0
            val n = ring.size / 2
            var j = n - 1
            for (i in 0 until n) {
                sum += ring[j * 2].toDouble() * ring[i * 2 + 1] - ring[i * 2].toDouble() * ring[j * 2 + 1]
                j = i
            }
            return sum / 2.0
        }
    }
}

class VectorLayer internal constructor(val name: String) {
    var extent: Int = 4096
        internal set
    internal val keyIndex = HashMap<String, Int>()
    internal val values = ArrayList<Any?>()
    val features = ArrayList<VectorFeature>()
}

class VectorTile internal constructor(val layers: Map<String, VectorLayer>) {
    fun layer(name: String): VectorLayer? = layers[name]
}

/** Decodificador de Mapbox Vector Tiles 2.x. Acepta el cuerpo tal cual o comprimido con gzip. */
object MvtDecoder {
    /** [wanted] = capas que interesan (null = todas); las demás se saltan sin decodificar. */
    fun decode(bytes: ByteArray, wanted: Set<String>? = null): VectorTile {
        val data = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        } else {
            bytes
        }
        val layers = LinkedHashMap<String, VectorLayer>()
        val pbf = Pbf(data)
        while (pbf.next()) {
            if (pbf.tag == 3 && pbf.wireType == 2) {
                val layer = decodeLayer(pbf.sub(), wanted)
                if (layer != null) layers[layer.name] = layer
            } else {
                pbf.skip()
            }
        }
        return VectorTile(layers)
    }

    private fun decodeLayer(pbf: Pbf, wanted: Set<String>?): VectorLayer? {
        // El nombre suele ir primero, pero el formato no lo garantiza: los elementos se decodifican al final.
        var name: String? = null
        var extent = 4096
        val keys = ArrayList<String>()
        val values = ArrayList<Any?>()
        val featureReaders = ArrayList<Pbf>()
        while (pbf.next()) {
            when (pbf.tag) {
                1 -> {
                    name = pbf.string()
                    if (wanted != null && name !in wanted) return null
                }
                2 -> featureReaders.add(pbf.sub())
                3 -> keys.add(pbf.string())
                4 -> values.add(decodeValue(pbf.sub()))
                5 -> extent = pbf.varint().toInt()
                else -> pbf.skip()
            }
        }
        val layer = VectorLayer(name ?: return null)
        layer.extent = extent
        keys.forEachIndexed { i, k -> layer.keyIndex[k] = i }
        layer.values.addAll(values)
        for (fr in featureReaders) decodeFeature(fr, layer)?.let { layer.features.add(it) }
        return layer
    }

    private fun decodeValue(pbf: Pbf): Any? {
        var v: Any? = null
        while (pbf.next()) {
            when (pbf.tag) {
                1 -> v = pbf.string()
                2 -> v = pbf.float().toDouble()
                3 -> v = pbf.double()
                4, 5 -> v = pbf.varint()
                6 -> v = zigzag(pbf.varint())
                7 -> v = pbf.varint() != 0L
                else -> pbf.skip()
            }
        }
        return v
    }

    private fun zigzag(n: Long): Long = (n ushr 1) xor -(n and 1)

    private fun decodeFeature(pbf: Pbf, layer: VectorLayer): VectorFeature? {
        var type = GeomType.UNKNOWN
        var tags = IntArray(0)
        var geom: Pbf? = null
        while (pbf.next()) {
            when (pbf.tag) {
                2 -> {
                    val p = pbf.sub()
                    val list = ArrayList<Int>()
                    while (p.hasMore()) list.add(p.varint().toInt())
                    tags = list.toIntArray()
                }
                3 -> type = when (pbf.varint().toInt()) {
                    1 -> GeomType.POINT
                    2 -> GeomType.LINE
                    3 -> GeomType.POLYGON
                    else -> GeomType.UNKNOWN
                }
                4 -> geom = pbf.sub()
                else -> pbf.skip()
            }
        }
        val g = geom ?: return null
        if (type == GeomType.UNKNOWN) return null
        return VectorFeature(type, decodeGeometry(g, type), tags, layer)
    }

    private fun decodeGeometry(pbf: Pbf, type: GeomType): List<FloatArray> {
        val parts = ArrayList<FloatArray>()
        var cur = FloatArray(32)
        var n = 0
        var x = 0
        var y = 0

        fun flush() {
            if (n > 0) parts.add(cur.copyOf(n))
            n = 0
        }

        fun push() {
            if (n + 2 > cur.size) cur = cur.copyOf(cur.size * 2)
            cur[n++] = x.toFloat()
            cur[n++] = y.toFloat()
        }

        while (pbf.hasMore()) {
            val cmdInt = pbf.varint().toInt()
            val cmd = cmdInt and 7
            val count = cmdInt ushr 3
            when (cmd) {
                1 -> repeat(count) { // MoveTo: empieza un trozo nuevo
                    x += zigzag(pbf.varint()).toInt()
                    y += zigzag(pbf.varint()).toInt()
                    flush()
                    push()
                }
                2 -> repeat(count) { // LineTo
                    x += zigzag(pbf.varint()).toInt()
                    y += zigzag(pbf.varint()).toInt()
                    push()
                }
                7 -> if (type == GeomType.POLYGON) flush() // ClosePath: el anillo queda sin repetir el primero
                else -> throw IllegalArgumentException("comando MVT $cmd desconocido")
            }
        }
        flush()
        return parts
    }
}
