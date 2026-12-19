package com.nothingmaps.map.data

/** Lector mínimo de Protocol Buffers sobre un ByteArray (solo lo que usa MVT). */
internal class Pbf(private val buf: ByteArray, var pos: Int = 0, private val end: Int = buf.size) {
    var tag = 0
        private set
    var wireType = 0
        private set

    /** Avanza al siguiente campo; false al acabar el mensaje. */
    fun next(): Boolean {
        if (pos >= end) return false
        val key = varint().toInt()
        tag = key ushr 3
        wireType = key and 7
        return true
    }

    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            if (pos >= end) throw IllegalArgumentException("PBF truncado")
            val b = buf[pos++].toInt()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
            if (shift > 63) throw IllegalArgumentException("varint demasiado largo")
        }
    }

    fun float(): Float {
        need(4)
        val v = (buf[pos].toInt() and 0xFF) or ((buf[pos + 1].toInt() and 0xFF) shl 8) or
            ((buf[pos + 2].toInt() and 0xFF) shl 16) or ((buf[pos + 3].toInt() and 0xFF) shl 24)
        pos += 4
        return Float.fromBits(v)
    }

    fun double(): Double {
        need(8)
        var v = 0L
        for (i in 0 until 8) v = v or ((buf[pos + i].toLong() and 0xFF) shl (8 * i))
        pos += 8
        return Double.fromBits(v)
    }

    fun string(): String {
        val len = varint().toInt()
        need(len)
        val s = String(buf, pos, len, Charsets.UTF_8)
        pos += len
        return s
    }

    /** Submensaje o campo «packed»: devuelve un lector acotado y salta su contenido en este. */
    fun sub(): Pbf {
        val len = varint().toInt()
        need(len)
        val p = Pbf(buf, pos, pos + len)
        pos += len
        return p
    }

    fun hasMore(): Boolean = pos < end

    fun skip() {
        when (wireType) {
            0 -> varint()
            1 -> { need(8); pos += 8 }
            2 -> { val len = varint().toInt(); need(len); pos += len }
            5 -> { need(4); pos += 4 }
            else -> throw IllegalArgumentException("wire type $wireType no soportado")
        }
    }

    private fun need(n: Int) {
        if (n < 0 || pos + n > end) throw IllegalArgumentException("PBF truncado")
    }
}
