package com.nothingmaps.core.map.surface

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Velocímetro y señal de límite del coche (boceto F10-C): sitio en el área estable, medidas y cuándo va en rojo. */
class SpeedBadgeGeometryTest {

    @Test
    fun vanAbajoALaIzquierdaDelAreaEstableConSuMargen() {
        // 1920×720 a 160 dpi (1 dp = 1 px) con el área estable empezando tras la tarjeta de maniobra.
        val l = SpeedBadgeGeometry.layout(areaLeft = 620, areaBottom = 700, density = 1f)
        assertEquals(620 + 16 + 38f, l.speedCx)
        assertEquals(700 - 16 - 38f, l.speedCy)
        assertEquals(38f, l.speedRadius)
        // La señal, a su derecha a 10 dp y centrada en alto con el velocímetro (como en el móvil).
        assertEquals(l.speedCx + 38f + 10f + 26f, l.limitCx)
        assertEquals(l.speedCy, l.limitCy)
        assertEquals(26f, l.limitRadius)
        // Todo dentro del área: nada se sale por la izquierda ni por abajo.
        assertTrue(l.speedCx - l.speedRadius >= 620f)
        assertTrue(l.speedCy + l.speedRadius <= 700f)
    }

    @Test
    fun escalaConLaDensidadDeLaPantallaDelCoche() {
        val a = SpeedBadgeGeometry.layout(0, 480, density = 1f)
        val b = SpeedBadgeGeometry.layout(0, 960, density = 2f)
        assertEquals(a.speedRadius * 2, b.speedRadius)
        assertEquals(a.limitRing * 2, b.limitRing)
        assertEquals(a.speedCx * 2, b.speedCx)
        assertEquals(a.speedCy * 2, b.speedCy)
    }

    @Test
    fun proporcionesDelMovilYDelBoceto() {
        // Móvil: 64 dp y 42 dp (0,66); boceto C: 52 y 36 px (0,69). Aro de la señal = diámetro / 10,5.
        val ratio = SpeedBadgeGeometry.LIMIT_DP / SpeedBadgeGeometry.SPEED_DP
        assertTrue(ratio in 0.65f..0.70f, "proporción $ratio")
        assertEquals(SpeedBadgeGeometry.LIMIT_DP / 10.5f, SpeedBadgeGeometry.LIMIT_RING_DP)
    }

    @Test
    fun elBordeVaEnRojoSoloPorEncimaDelLimite() {
        assertTrue(SpeedReadout(92, 80).overLimit)
        assertFalse(SpeedReadout(80, 80).overLimit)
        assertFalse(SpeedReadout(92, null).overLimit)
    }
}
