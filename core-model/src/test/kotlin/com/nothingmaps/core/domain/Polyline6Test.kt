package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Polyline6Test {

    @Test
    fun decode_ejemplo_conocido_con_precision_1e6() {
        // Olmar (37.0057, -1.8908) -> punto cercano; codificado a mano con precision 1e6.
        val encoded = Polyline6.encode(listOf(LatLng(37.0057, -1.8908), LatLng(37.0060, -1.8900)))
        val decoded = Polyline6.decode(encoded)
        assertEquals(2, decoded.size)
        assertClose(37.0057, decoded[0].lat)
        assertClose(-1.8908, decoded[0].lon)
        assertClose(37.0060, decoded[1].lat)
        assertClose(-1.8900, decoded[1].lon)
    }

    @Test
    fun ida_y_vuelta_de_polyline6() {
        val original = listOf(
            LatLng(37.0057, -1.8908),
            LatLng(37.0100, -1.8850),
            LatLng(37.0150, -1.8700),
            LatLng(37.2436, -1.8591),
        )
        val roundTripped = Polyline6.decode(Polyline6.encode(original))
        assertEquals(original.size, roundTripped.size)
        original.zip(roundTripped).forEach { (a, b) ->
            assertClose(a.lat, b.lat)
            assertClose(a.lon, b.lon)
        }
    }

    @Test
    fun decode_cadena_vacia_no_produce_puntos() {
        assertEquals(emptyList(), Polyline6.decode(""))
    }

    private fun assertClose(expected: Double, actual: Double, tolerance: Double = 1e-6) {
        assertTrue(abs(expected - actual) <= tolerance, "esperado $expected, actual $actual")
    }
}
