package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Velocidad del mini velocímetro (bici, a pie y grabación libre): la del fix si la trae y, si no, la calculada con
 * el fix anterior. Suavizada con la mediana de los últimos [window] valores (un pico suelto del GPS no se ve),
 * redondeada a entero, 0 por debajo de [stoppedKmh] (parado) y actualizada como mucho una vez cada
 * [minIntervalMs] según el tiempo de los fixes (no el reloj de pared: tests deterministas).
 *
 * [current] es null hasta tener un primer valor. La velocidad caduca: [valueAt] da null si el último fix llegó hace
 * más de [staleMs] (túnel, GPS perdido, servicio parado), para no dejar un número congelado en pantalla.
 * No es seguro entre hilos: quien lo comparta, sincroniza.
 */
class SpeedSmoother(
    private val window: Int = 3,
    private val minIntervalMs: Long = 1_000,
    private val stoppedKmh: Double = 1.0,
    private val maxAccuracyForDerivedM: Float = 50f,
    private val staleMs: Long = 3_000,
) {
    private val samples = ArrayDeque<Double>()
    private var lastFix: LocationFix? = null
    private var lastUpdateMs: Long? = null
    private var lastReceivedMs: Long? = null

    var current: Int? = null
        private set

    fun reset() {
        samples.clear()
        lastFix = null
        lastUpdateMs = null
        lastReceivedMs = null
        current = null
    }

    /**
     * Lo que se enseña en [nowMs] (mismo reloj que `receivedAtMs` de [add]): [current], o null si el último fix es
     * de hace más de [staleMs].
     */
    fun valueAt(nowMs: Long): Int? {
        val received = lastReceivedMs ?: return null
        return if (nowMs - received > staleMs) null else current
    }

    /**
     * Añade un fix y devuelve la velocidad a mostrar (km/h, entero). [receivedAtMs]: cuándo llegó, en el reloj con el
     * que luego se pregunta [valueAt] (por defecto el tiempo del propio fix).
     */
    fun add(fix: LocationFix, receivedAtMs: Long = fix.timeMs): Int? {
        val previous = lastFix
        if (previous != null && fix.timeMs <= previous.timeMs) return current
        lastReceivedMs = receivedAtMs
        val kmh = fix.speedMps?.let { it * 3.6 } ?: derivedKmh(previous, fix)
        lastFix = fix
        if (kmh == null || kmh.isNaN() || kmh < 0.0) return current
        samples.addLast(kmh)
        while (samples.size > window) samples.removeFirst()
        val last = lastUpdateMs
        if (last == null || fix.timeMs - last >= minIntervalMs) {
            val median = median(samples)
            current = if (median < stoppedKmh) 0 else median.roundToInt()
            lastUpdateMs = fix.timeMs
        }
        return current
    }

    private fun derivedKmh(previous: LocationFix?, fix: LocationFix): Double? {
        if (previous == null) return null
        if (previous.accuracyM > maxAccuracyForDerivedM || fix.accuracyM > maxAccuracyForDerivedM) return null
        val dtS = (fix.timeMs - previous.timeMs) / 1_000.0
        if (dtS <= 0.0) return null
        return haversineM(previous.position, fix.position) / dtS * 3.6
    }

    private fun median(values: Collection<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private companion object {
        const val EARTH_RADIUS_M = 6_371_000.0

        fun haversineM(a: LatLng, b: LatLng): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - min(1.0, h)))
        }
    }
}
