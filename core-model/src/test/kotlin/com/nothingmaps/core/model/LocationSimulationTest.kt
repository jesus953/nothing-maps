package com.nothingmaps.core.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocationSimulationTest {

    @Test
    fun noop_de_release_nunca_se_activa_ni_desvia() {
        NoopLocationSimulation.enable()
        assertFalse(NoopLocationSimulation.enabled.value)
        assertFalse(NoopLocationSimulation.injectDeviation())
        assertFalse(NoopLocationSimulation.injectDeviation(meters = 100.0, seconds = 5.0))
        NoopLocationSimulation.disable()
        assertFalse(NoopLocationSimulation.enabled.value)
    }

    @Test
    fun desvio_por_defecto_supera_el_umbral_de_coche_y_los_5_fixes_de_d12() {
        assertTrue(LocationSimulation.DEFAULT_DEVIATION_M > NavThresholds.forMode(TravelMode.COCHE).offRouteM)
        assertTrue(LocationSimulation.DEFAULT_DEVIATION_S > NavThresholds.forMode(TravelMode.COCHE).offRouteSamples)
    }

    @Test
    fun los_valores_por_defecto_del_contrato_llegan_a_la_implementacion() {
        val fake = RecordingSimulation()
        fake.enable()
        assertTrue(fake.injectDeviation())
        assertEquals(LocationSimulation.DEFAULT_DEVIATION_M to LocationSimulation.DEFAULT_DEVIATION_S, fake.last)
    }

    private class RecordingSimulation : LocationSimulation {
        private val on = MutableStateFlow(false)
        override val enabled: StateFlow<Boolean> = on
        var last: Pair<Double, Double>? = null
        override fun enable() { on.value = true }
        override fun disable() { on.value = false }
        override fun injectDeviation(meters: Double, seconds: Double): Boolean {
            if (!on.value) return false
            last = meters to seconds
            return true
        }
    }
}
