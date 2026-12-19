package com.nothingmaps.feature.auto.mirror

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkedGateTest {
    private fun kmh(v: Float) = v / 3.6f

    @Test fun startsParkedAndIgnoresFixesWithoutSpeed() {
        val g = ParkedGate()
        assertTrue(g.parked)
        assertFalse(g.onFix(null, 0))
        assertTrue(g.parked)
    }

    @Test fun walkingPaceKeepsItParked() {
        val g = ParkedGate()
        g.onFix(kmh(4f), 0)
        assertTrue(g.parked)
    }

    @Test fun drivingPausesTheMirrorAtOnce() {
        val g = ParkedGate()
        assertTrue(g.onFix(kmh(6f), 0))
        assertFalse(g.parked)
    }

    @Test fun needsThreeSlowSecondsToResume() {
        val g = ParkedGate()
        g.onFix(kmh(30f), 0)
        g.onFix(kmh(1f), 1_000)
        g.onFix(kmh(0f), 3_000)
        assertFalse(g.parked)
        assertTrue(g.onFix(kmh(0f), 4_000))
        assertTrue(g.parked)
    }

    @Test fun creepingAtATrafficLightRestartsTheWait() {
        val g = ParkedGate()
        g.onFix(kmh(30f), 0)
        g.onFix(kmh(0f), 1_000)
        g.onFix(kmh(3f), 3_000)   // entre 2 y 5 km/h: ni parado ni en marcha, la espera vuelve a empezar
        g.onFix(kmh(0f), 4_500)
        assertFalse(g.onFix(kmh(0f), 6_000))
        assertFalse(g.parked)
        g.onFix(kmh(0f), 7_500)
        assertTrue(g.parked)
    }
}
