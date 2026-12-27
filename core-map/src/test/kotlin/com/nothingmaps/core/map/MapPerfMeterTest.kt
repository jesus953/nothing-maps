package com.nothingmaps.core.map

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MapPerfMeterTest {
    private fun ms(v: Double) = (v * 1_000_000).toLong()

    @Test
    fun `un segundo con un fotograma cada 20 ms da 50 fps con su tiempo medio`() {
        MapPerfMeter.resetForTest()
        var now = 1_000_000_000L
        repeat(51) { MapPerfMeter.onFrame(now, 6.0); now += ms(20.0) }
        assertEquals("50 fps · 6 ms · peor 20 ms", MapPerfMeter.text.value)
    }

    @Test
    fun `los tirones se ven en los fps y en el peor hueco`() {
        MapPerfMeter.resetForTest()
        var now = 5_000_000_000L
        repeat(5) { MapPerfMeter.onFrame(now, 290.0); now += ms(300.0) }
        assertEquals("3 fps · 290 ms · peor 300 ms", MapPerfMeter.text.value)
    }

    @Test
    fun `el mapa quieto no cuenta como tiron`() {
        MapPerfMeter.resetForTest()
        var now = 1_000_000_000L
        repeat(10) { MapPerfMeter.onFrame(now, 5.0); now += ms(16.0) }
        now += ms(8_000.0) // ocho segundos parado
        repeat(10) { MapPerfMeter.onFrame(now, 5.0); now += ms(16.0) }
        assertNull(MapPerfMeter.text.value, "dos ráfagas cortas separadas por una pausa no completan un tramo")
    }
}
