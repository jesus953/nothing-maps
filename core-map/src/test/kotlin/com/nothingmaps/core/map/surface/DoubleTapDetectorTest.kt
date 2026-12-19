package com.nothingmaps.core.map.surface

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class DoubleTapDetectorTest {

    private val slop = 48f // 48 dp a 160 dpi

    @Test
    fun dos_toques_cerca_y_rapidos_son_doble_toque() {
        val d = DoubleTapDetector(timeoutMs = 300)
        assertFalse(d.onTap(400f, 200f, atMs = 1_000, slopPx = slop))
        assertTrue(d.onTap(410f, 205f, atMs = 1_250, slopPx = slop))
    }

    @Test
    fun el_segundo_toque_tarde_empieza_otro_doble_toque() {
        val d = DoubleTapDetector(timeoutMs = 300)
        assertFalse(d.onTap(400f, 200f, atMs = 1_000, slopPx = slop))
        assertFalse(d.onTap(400f, 200f, atMs = 1_301, slopPx = slop))
        assertTrue(d.onTap(400f, 200f, atMs = 1_500, slopPx = slop))
    }

    @Test
    fun el_segundo_toque_lejos_no_es_doble_toque() {
        val d = DoubleTapDetector(timeoutMs = 300)
        assertFalse(d.onTap(400f, 200f, atMs = 1_000, slopPx = slop))
        assertFalse(d.onTap(449f, 200f, atMs = 1_100, slopPx = slop))
    }

    @Test
    fun tres_toques_seguidos_son_un_doble_toque_y_un_primero() {
        val d = DoubleTapDetector(timeoutMs = 300)
        assertFalse(d.onTap(400f, 200f, atMs = 1_000, slopPx = slop))
        assertTrue(d.onTap(400f, 200f, atMs = 1_100, slopPx = slop))
        assertFalse(d.onTap(400f, 200f, atMs = 1_200, slopPx = slop))
    }

    @Test
    fun frame_stats_mediana_y_p90_por_ventana() {
        val stats = FrameStats()
        (1..10).forEach { stats.add(it.toDouble(), atMs = it * 16L) }
        val window = stats.closeWindow()
        assertEquals(10, window.count)
        assertEquals(6.0, window.medianMs) // índice redondeado de (n-1)·0,5 = 4,5 → 5
        assertEquals(9.0, window.p90Ms)
        assertEquals(16.0, window.medianIntervalMs)
        assertEquals(0, stats.windowCount)
        assertEquals(10, stats.total()?.count)
    }
}
