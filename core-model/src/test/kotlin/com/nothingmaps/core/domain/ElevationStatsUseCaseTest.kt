package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ElevationSample
import kotlin.test.Test
import kotlin.test.assertEquals

class ElevationStatsUseCaseTest {
    private val useCase = ElevationStatsUseCase()

    @Test
    fun min_max_ascenso_y_descenso() {
        val samples = listOf(
            ElevationSample(0.0, 100.0),
            ElevationSample(20.0, 105.0),
            ElevationSample(40.0, 95.0),
            ElevationSample(60.0, 110.0),
        )
        val profile = useCase(samples)
        assertEquals(95.0, profile.minM)
        assertEquals(110.0, profile.maxM)
        assertEquals(20.0, profile.ascentM)   // +5, +15
        assertEquals(10.0, profile.descentM)  // -10
    }

    @Test
    fun pendiente_maxima_sobre_tramos_de_20m_con_mediana_de_3() {
        // Grades por tramo (20 m): 5,5,5,80,5,5 -- el 80 es un pico espurio de un solo tramo.
        val samples = listOf(
            ElevationSample(0.0, 0.0),
            ElevationSample(20.0, 1.0),    // grade 5
            ElevationSample(40.0, 2.0),    // grade 5
            ElevationSample(60.0, 3.0),    // grade 5
            ElevationSample(80.0, 19.0),   // grade 80 (espurio)
            ElevationSample(100.0, 20.0),  // grade 5
            ElevationSample(120.0, 21.0),  // grade 5
        )
        val profile = useCase(samples)
        assertApprox(5.0, profile.maxGradePct)
    }

    @Test
    fun serie_sin_pico_espurio_reporta_la_pendiente_real() {
        val samples = listOf(
            ElevationSample(0.0, 0.0),
            ElevationSample(20.0, 1.0),   // grade 5
            ElevationSample(40.0, 5.0),   // grade 20
            ElevationSample(60.0, 9.0),   // grade 20
            ElevationSample(80.0, 10.0),  // grade 5
        )
        val profile = useCase(samples)
        assertApprox(20.0, profile.maxGradePct)
    }

    @Test
    fun sin_muestras_da_perfil_vacio() {
        val profile = useCase(emptyList())
        assertEquals(0.0, profile.minM)
        assertEquals(0.0, profile.maxM)
        assertEquals(0.0, profile.maxGradePct)
    }

    private fun assertApprox(expected: Double, actual: Double, tolerance: Double = 0.001) {
        kotlin.test.assertTrue(
            kotlin.math.abs(expected - actual) <= tolerance,
            "esperado $expected, actual $actual",
        )
    }
}
