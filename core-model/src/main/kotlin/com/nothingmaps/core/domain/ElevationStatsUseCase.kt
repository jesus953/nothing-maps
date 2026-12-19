package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import kotlin.math.abs

/**
 * Calcula el perfil de altimetria a partir de las muestras de Valhalla /height (resample_distance ~20 m, brief
 * SS10.1/SS10.2). La pendiente maxima se calcula sobre los tramos entre muestras consecutivas y se filtra con una
 * mediana de 3 para que un pico espurio (un unico tramo) no la determine.
 */
class ElevationStatsUseCase {
    operator fun invoke(samples: List<ElevationSample>): ElevationProfile {
        if (samples.isEmpty()) return ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0)
        val minM = samples.minOf { it.elevationM }
        val maxM = samples.maxOf { it.elevationM }
        var ascent = 0.0
        var descent = 0.0
        val grades = mutableListOf<Double>()
        for (i in 0 until samples.size - 1) {
            val dDist = samples[i + 1].distanceM - samples[i].distanceM
            val dElev = samples[i + 1].elevationM - samples[i].elevationM
            if (dElev > 0) ascent += dElev else descent += -dElev
            if (dDist > 0) grades += dElev / dDist * 100.0
        }
        val filtered = medianFilter3(grades)
        val maxGrade = filtered.maxOfOrNull { abs(it) } ?: 0.0
        return ElevationProfile(samples, minM, maxM, ascent, descent, maxGrade)
    }

    /** Mediana de 3 (ventana centrada, bordes repitiendo el extremo) para descartar picos aislados. */
    private fun medianFilter3(values: List<Double>): List<Double> {
        if (values.size < 3) return values
        return values.indices.map { i ->
            val a = values[if (i == 0) 0 else i - 1]
            val b = values[i]
            val c = values[if (i == values.size - 1) values.size - 1 else i + 1]
            listOf(a, b, c).sorted()[1]
        }
    }
}
