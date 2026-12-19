package com.nothingmaps.core.ui.components.viz

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Test JVM puro (sin Robolectric) de `litDots(h, hmin, hmax) = 1 + round((h−hmin)/(hmax−hmin)×6)`
 * (brief §7.6), pedido explícitamente por T1.3.
 */
class DotBarLitDotsTest {

    @Test
    fun `minimo enciende 1 punto`() {
        assertEquals(1, litDots(h = 9f, hmin = 9f, hmax = 117f))
    }

    @Test
    fun `maximo enciende 7 puntos`() {
        assertEquals(7, litDots(h = 117f, hmin = 9f, hmax = 117f))
    }

    @Test
    fun `punto medio redondea segun la formula del brief`() {
        // (63-9)/(117-9) * 6 = 3.0 -> 1 + 3 = 4
        assertEquals(4, litDots(h = 63f, hmin = 9f, hmax = 117f))
    }

    @Test
    fun `redondeo hacia arriba en el punto medio`() {
        // (72-9)/(117-9)*6 = 3.5 exacto -> round(3.5) = 4 (Math.round redondea el .5 hacia arriba) -> 1+4 = 5
        assertEquals(5, litDots(h = 72f, hmin = 9f, hmax = 117f))
    }

    @Test
    fun `perfil llano no divide por cero`() {
        assertEquals(1, litDots(h = 40f, hmin = 40f, hmax = 40f))
    }

    @Test
    fun `generaliza a otras alturas de fila`() {
        // rows = 5 -> 1 + round(frac * 4)
        assertEquals(1, litDots(h = 0f, hmin = 0f, hmax = 100f, rows = 5))
        assertEquals(5, litDots(h = 100f, hmin = 0f, hmax = 100f, rows = 5))
        assertEquals(3, litDots(h = 50f, hmin = 0f, hmax = 100f, rows = 5))
    }
}
