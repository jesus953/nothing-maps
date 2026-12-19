package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng

/**
 * Codificacion polyline de Valhalla: variante del algoritmo de Google con precision 1e6
 * (en vez de la 1e5 habitual). Usada en `shape` de /route y en peticiones a /height y /trace_attributes.
 */
object Polyline6 {
    private const val PRECISION = 1_000_000.0

    fun decode(s: String): List<LatLng> {
        val points = mutableListOf<LatLng>()
        var index = 0
        var lat = 0L
        var lng = 0L
        while (index < s.length) {
            val (dLat, i1) = readValue(s, index)
            index = i1
            lat += dLat
            val (dLng, i2) = readValue(s, index)
            index = i2
            lng += dLng
            points.add(LatLng(lat / PRECISION, lng / PRECISION))
        }
        return points
    }

    fun encode(p: List<LatLng>): String {
        val sb = StringBuilder()
        var prevLat = 0L
        var prevLng = 0L
        for (point in p) {
            val lat = Math.round(point.lat * PRECISION)
            val lng = Math.round(point.lon * PRECISION)
            encodeValue(lat - prevLat, sb)
            encodeValue(lng - prevLng, sb)
            prevLat = lat
            prevLng = lng
        }
        return sb.toString()
    }

    /** Lee un valor delta con signo (zig-zag) a partir de `start`; devuelve el valor y el indice siguiente. */
    private fun readValue(s: String, start: Int): Pair<Long, Int> {
        var index = start
        var result = 0L
        var shift = 0
        var b: Int
        do {
            b = s[index].code - 63
            index++
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
        } while (b >= 0x20)
        val delta = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return delta to index
    }

    private fun encodeValue(v: Long, sb: StringBuilder) {
        var value = v shl 1
        if (v < 0) value = value.inv()
        while (value >= 0x20) {
            sb.append(((0x20 or (value and 0x1f).toInt()) + 63).toChar())
            value = value shr 5
        }
        sb.append((value.toInt() + 63).toChar())
    }
}
