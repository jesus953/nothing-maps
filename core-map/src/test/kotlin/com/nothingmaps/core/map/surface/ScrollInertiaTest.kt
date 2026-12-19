package com.nothingmaps.core.map.surface

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Test

class ScrollInertiaTest {

    @Test
    fun velocidad_con_los_arrastres_de_la_ultima_ventana() {
        val inertia = ScrollInertia(windowMs = 100)
        // 10 px cada 16 ms durante 160 ms: solo cuentan los de los últimos 100 ms.
        for (i in 0..10) inertia.add(10f, -5f, atMs = 1_000L + i * 16)
        val v = assertNotNull(inertia.velocityPxPerS())
        assertEquals(625f, v.first, 1f) // 10 px / 16 ms
        assertEquals(-312.5f, v.second, 1f)
    }

    @Test
    fun un_solo_arrastre_no_da_velocidad() {
        val inertia = ScrollInertia(windowMs = 100)
        inertia.add(40f, 0f, atMs = 1_000)
        assertNull(inertia.velocityPxPerS())
    }

    @Test
    fun clear_olvida_el_gesto_anterior() {
        val inertia = ScrollInertia(windowMs = 100)
        inertia.add(40f, 0f, atMs = 1_000)
        inertia.add(40f, 0f, atMs = 1_010)
        inertia.clear()
        assertNull(inertia.velocityPxPerS())
    }
}
