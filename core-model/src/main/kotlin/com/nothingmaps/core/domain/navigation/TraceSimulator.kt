package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * Simula una traza GPS a 1 Hz sobre una [RouteGeometry] (T6.1a): velocidad constante, ruido gaussiano
 * con semilla (reproducible), desvío lateral sostenido y huecos de señal (fixes omitidos, p.ej. un
 * túnel). El motor nunca usa el reloj de pared: cada fix lleva su propio `timeMs` (D-28), por eso los
 * tests con este simulador son deterministas. También la usa `SimulatedLocationProvider` en debug (D-13).
 */
class TraceSimulator(private val geometry: RouteGeometry) {

    /** Posición y rumbo "limpios" (sin ruido) en el segundo [t] desde el inicio de la ventana simulada. */
    data class RawFix(val t: Int, val alongM: Double, val point: LatLng, val bearingDeg: Float)

    /** Recorre la geometría de [fromM] a [toM] (puede ir hacia atrás) a [speedMps], un punto por segundo. */
    fun raw(speedMps: Double, fromM: Double = 0.0, toM: Double = geometry.lengthM): List<RawFix> {
        require(speedMps > 0.0) { "speedMps debe ser positivo" }
        val direction = if (toM >= fromM) 1.0 else -1.0
        val steps = (kotlin.math.abs(toM - fromM) / speedMps).toInt()
        return (0..steps).map { t ->
            val along = (fromM + direction * speedMps * t).coerceIn(0.0, geometry.lengthM)
            val bearing = geometry.bearingAt(along)
            RawFix(t, along, geometry.pointAt(along), bearing)
        }
    }

    /**
     * Traza lista para alimentar [com.nothingmaps.core.model.NavigationEngine.onFix]: a partir de [raw],
     * añade ruido gaussiano de desviación típica [noiseSigmaM] (con [seed], 0 = sin ruido), un desvío
     * lateral sostenido de [lateralOffsetM] (positivo = a la derecha del rumbo) y omite los fixes cuyo
     * segundo [t] cae en [gapFromS]..[gapToS] (hueco de GPS). [startTimeMs] es el tiempo del primer fix.
     */
    fun fixes(
        speedMps: Double,
        fromM: Double = 0.0,
        toM: Double = geometry.lengthM,
        seed: Long = 0L,
        noiseSigmaM: Double = 0.0,
        lateralOffsetM: Double = 0.0,
        gapFromS: Int? = null,
        gapToS: Int? = null,
        startTimeMs: Long = 0L,
    ): List<LocationFix> {
        val random = Random(seed)
        return raw(speedMps, fromM, toM).mapNotNull { r ->
            if (gapFromS != null && r.t >= gapFromS && r.t <= (gapToS ?: gapFromS)) return@mapNotNull null
            val lateral = lateralOffsetM + if (noiseSigmaM > 0.0) random.nextGaussian() * noiseSigmaM else 0.0
            val forward = if (noiseSigmaM > 0.0) random.nextGaussian() * noiseSigmaM else 0.0
            LocationFix(
                position = offset(r.point, r.bearingDeg, lateralM = lateral, forwardM = forward),
                accuracyM = if (noiseSigmaM > 0.0) (noiseSigmaM * 2.0).toFloat() else 5f,
                bearingDeg = r.bearingDeg,
                speedMps = speedMps.toFloat(),
                timeMs = startTimeMs + r.t * 1_000L,
            )
        }
    }

    /**
     * Un único fix limpio a [alongM] metros del inicio, con [lateralOffsetM] a la derecha del rumbo. Lo usa la
     * ubicación simulada de depuración (D-13), que avanza en vivo y no puede precalcular la traza entera.
     */
    fun fixAt(alongM: Double, speedMps: Double, timeMs: Long, lateralOffsetM: Double = 0.0): LocationFix {
        val along = alongM.coerceIn(0.0, geometry.lengthM)
        val bearing = geometry.bearingAt(along)
        return LocationFix(
            position = offset(geometry.pointAt(along), bearing, lateralM = lateralOffsetM, forwardM = 0.0),
            accuracyM = 5f,
            bearingDeg = bearing,
            speedMps = speedMps.toFloat(),
            timeMs = timeMs,
        )
    }

    /** Desplaza [p] [lateralM] a la derecha del rumbo [bearingDeg] y [forwardM] en la dirección del rumbo. */
    private fun offset(p: LatLng, bearingDeg: Float, lateralM: Double, forwardM: Double): LatLng {
        val perpRad = Math.toRadians(bearingDeg + 90.0)
        val fwdRad = Math.toRadians(bearingDeg.toDouble())
        val dx = lateralM * sin(perpRad) + forwardM * sin(fwdRad)
        val dy = lateralM * cos(perpRad) + forwardM * cos(fwdRad)
        val latRad = Math.toRadians(p.lat)
        val dLat = Math.toDegrees(dy / EARTH_RADIUS_M)
        val dLon = Math.toDegrees(dx / (EARTH_RADIUS_M * cos(latRad)))
        return LatLng(p.lat + dLat, p.lon + dLon)
    }

    private companion object {
        const val EARTH_RADIUS_M = 6_371_000.0
    }
}
