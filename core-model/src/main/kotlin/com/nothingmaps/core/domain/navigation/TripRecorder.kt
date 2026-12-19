package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Resumen de lo realmente recorrido en una sesión de navegación (pedido del cliente, PROGRESO §8). */
data class TripSummary(
    val distanceM: Double,
    val movingTimeS: Double,
    val elapsedS: Double,
    val avgSpeedKmh: Double,      // distancia / tiempo en movimiento; 0 si no hubo movimiento
    val maxSpeedKmh: Double,
    // Traza COMPLETA recorrida (puntos suavizados que sumaron distancia): la que se enseña en el mapa del resumen y se
    // guarda en el historial (D-41). Sin simplificar ni recortar; solo quien la manda a Valhalla la reduce.
    val track: List<LatLng>,
    // Tiempo en pausa de la grabación libre (huecos entre pausar y el primer fix al reanudar). [elapsedS] va del
    // primer al último fix, con las pausas; la duración sin ellas es [activeS].
    val pausedS: Double = 0.0,
) {
    /** Duración sin las pausas de la grabación libre (en navegación, igual a [elapsedS]). */
    val activeS: Double get() = elapsedS - pausedS

    companion object {
        val EMPTY = TripSummary(0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
    }
}

/**
 * Registra los fixes REALES de una sesión (no la posición proyectada del motor) y calcula distancia, tiempo en
 * movimiento y velocidades media y máxima. Puro y sin reloj de pared: usa `LocationFix.timeMs`, así que los tests
 * con [TraceSimulator] son deterministas.
 *
 * Filtros contra el ruido del GPS:
 * - Se descartan los fixes con precisión peor que [maxAccuracyM], los desordenados y los saltos imposibles
 *   (más de [maxPlausibleSpeedMps] desde el último fix bueno).
 * - La posición se suaviza con la media de los últimos [smoothingWindow] fixes: el ruido gaussiano independiente de
 *   un fix a otro inflaría la suma de tramos (cada tramo sumaría la componente lateral del ruido).
 * - Solo suma distancia cuando la posición suavizada se ha alejado al menos [minStepM] del último punto que sumó
 *   (los saltitos parado no cuentan) y el usuario se mueve (velocidad > [movingSpeedMps]).
 *
 * La traza es la de los fixes REALES, sin relación con la ruta: incluye los tramos fuera de ruta, los recálculos y
 * cualquier vuelta que dé el usuario. No se simplifica (un punto cada ≥ [minStepM] m en movimiento).
 *
 * Pausa (grabación libre, [pause]/[resume]): en pausa se ignoran los fixes; al reanudar, el primer fix empieza un
 * tramo nuevo (no suma la distancia ni el tiempo en movimiento del hueco, y el hueco va a [TripSummary.pausedS]).
 * La traza sigue siendo una sola lista: el mapa une el punto de pausa con el de reanudación.
 *
 * No es seguro entre hilos: quien lo comparta (servicio y UI) debe sincronizar.
 */
class TripRecorder(
    private val maxAccuracyM: Float = 30f,
    private val minStepM: Double = 3.0,
    private val movingSpeedMps: Double = 0.5,
    private val maxPlausibleSpeedMps: Double = 70.0,
    private val smoothingWindow: Int = 5,
) {
    private val window = ArrayDeque<LatLng>()
    private val track = mutableListOf<LatLng>()
    private var anchor: LatLng? = null          // último punto suavizado que sumó distancia
    private var lastGood: LocationFix? = null   // último fix aceptado (crudo)
    private var lastRejected: LocationFix? = null // último descartado por salto: si el siguiente casa con él, se reengancha
    private var lastSmoothed: LatLng? = null
    private var firstTimeMs: Long? = null
    private var distanceM = 0.0
    private var movingTimeMs = 0L
    private var maxSpeedMps = 0.0
    private var paused = false
    private var segmentBreak = false
    private var pausedMs = 0L

    val isPaused: Boolean get() = paused

    /** Deja de registrar hasta [resume]. Cierra el tramo hasta el último fix (la media móvil va unos metros detrás). */
    fun pause() {
        if (paused) return
        paused = true
        val last = lastGood ?: return
        val from = anchor ?: return
        if (movingTimeMs <= 0) return
        val tail = haversineM(from, last.position)
        if (tail >= minStepM) {
            distanceM += tail
            track += last.position
            anchor = last.position
        }
    }

    /** Vuelve a registrar; el siguiente fix bueno abre un tramo nuevo. */
    fun resume() {
        if (!paused) return
        paused = false
        if (lastGood != null) segmentBreak = true
    }

    fun reset() {
        paused = false
        segmentBreak = false
        pausedMs = 0L
        window.clear()
        track.clear()
        anchor = null
        lastGood = null
        lastRejected = null
        lastSmoothed = null
        firstTimeMs = null
        distanceM = 0.0
        movingTimeMs = 0L
        maxSpeedMps = 0.0
    }

    /** Estado para guardar en disco (grabación libre: sobrevivir a la muerte del proceso). null sin fixes. */
    fun snapshot(): TripRecorderSnapshot? {
        val last = lastGood ?: return null
        val first = firstTimeMs ?: return null
        return TripRecorderSnapshot(
            track = track.toList(),
            distanceM = distanceM,
            movingTimeMs = movingTimeMs,
            maxSpeedMps = maxSpeedMps,
            pausedMs = pausedMs,
            firstTimeMs = first,
            lastTimeMs = last.timeMs,
            lastPosition = last.position,
            anchor = anchor ?: last.position,
            paused = paused,
        )
    }

    /**
     * Vuelve al estado de [snapshot]. El primer fix después abre un tramo nuevo, como al reanudar una pausa: el hueco
     * hasta él (el proceso muerto) no suma distancia ni tiempo en movimiento y va a [TripSummary.pausedS].
     */
    fun restore(snapshot: TripRecorderSnapshot) {
        reset()
        track += snapshot.track
        distanceM = snapshot.distanceM
        movingTimeMs = snapshot.movingTimeMs
        maxSpeedMps = snapshot.maxSpeedMps
        pausedMs = snapshot.pausedMs
        firstTimeMs = snapshot.firstTimeMs
        lastGood = LocationFix(snapshot.lastPosition, 0f, null, null, snapshot.lastTimeMs)
        anchor = snapshot.anchor
        lastSmoothed = snapshot.lastPosition
        window.addLast(snapshot.lastPosition)
        paused = snapshot.paused
        segmentBreak = !snapshot.paused
    }

    fun add(fix: LocationFix) {
        if (paused) return
        if (fix.accuracyM > maxAccuracyM) return
        val prev = lastGood
        if (prev != null && segmentBreak) {
            if (fix.timeMs <= prev.timeMs) return
            // Primer fix tras la pausa: tramo nuevo, sin distancia ni movimiento desde el último fix antes de pausar.
            pausedMs += fix.timeMs - prev.timeMs
            segmentBreak = false
            window.clear()
            window.addLast(fix.position)
            anchor = fix.position
            track += fix.position
            lastSmoothed = fix.position
            lastGood = fix
            return
        }
        if (prev != null) {
            if (fix.timeMs <= prev.timeMs) return
            val dtS = (fix.timeMs - prev.timeMs) / 1_000.0
            val rawStep = haversineM(prev.position, fix.position)
            if (rawStep / dtS > maxPlausibleSpeedMps) {
                // ¿Era el último bueno el raro? Dos fixes seguidos coherentes entre sí pero lejos de él = el GPS se ha
                // recolocado (primer fix malo, señal recuperada): se reengancha aquí sin sumar el salto. Antes se
                // comparaba siempre con aquel punto y se descartaba el viaje entero (resumen a 0 m, 7-oct).
                val candidate = lastRejected
                lastRejected = fix
                if (candidate == null || fix.timeMs <= candidate.timeMs) return
                val candStep = haversineM(candidate.position, fix.position)
                if (candStep / ((fix.timeMs - candidate.timeMs) / 1_000.0) > maxPlausibleSpeedMps) return
                if (distanceM < minStepM) {
                    // Aún no había recorrido: el punto suelto se olvida (si no, el encuadre del resumen lo incluiría).
                    track.clear()
                    firstTimeMs = candidate.timeMs
                }
                window.clear()
                window.addLast(fix.position)
                anchor = fix.position
                track += fix.position
                lastSmoothed = fix.position
                lastGood = fix
                lastRejected = null
                return
            }
            lastRejected = null
        }

        window.addLast(fix.position)
        while (window.size > smoothingWindow) window.removeFirst()
        val smoothed = mean(window)

        if (prev == null) {
            firstTimeMs = fix.timeMs
            anchor = smoothed
            track += smoothed
        } else {
            val dtS = (fix.timeMs - prev.timeMs) / 1_000.0
            val derived = lastSmoothed?.let { haversineM(it, smoothed) / dtS } ?: 0.0
            val speed = fix.speedMps?.toDouble() ?: derived
            if (speed > movingSpeedMps) {
                movingTimeMs += fix.timeMs - prev.timeMs
                maxSpeedMps = max(maxSpeedMps, speed)
                val from = anchor ?: smoothed
                val step = haversineM(from, smoothed)
                if (step >= minStepM) {
                    distanceM += step
                    anchor = smoothed
                    track += smoothed
                }
            }
        }
        lastSmoothed = smoothed
        lastGood = fix
    }

    /**
     * Resumen hasta ahora. La media móvil va unos fixes por detrás de la posición real: el último tramo se completa
     * hasta el último fix bueno (si el usuario se movía), para no perder los últimos metros.
     */
    fun summary(): TripSummary {
        val first = firstTimeMs ?: return TripSummary.EMPTY
        val last = lastGood ?: return TripSummary.EMPTY
        var total = distanceM
        val points = track.toMutableList()
        val from = anchor
        val lastSpeed = last.speedMps?.toDouble()
        if (from != null && movingTimeMs > 0 && (lastSpeed == null || lastSpeed > movingSpeedMps)) {
            val tail = haversineM(from, last.position)
            if (tail >= minStepM) {
                total += tail
                points += last.position
            }
        }
        val movingS = movingTimeMs / 1_000.0
        return TripSummary(
            distanceM = total,
            movingTimeS = movingS,
            elapsedS = (last.timeMs - first) / 1_000.0,
            avgSpeedKmh = if (movingS > 0.0) total / movingS * 3.6 else 0.0,
            maxSpeedKmh = maxSpeedMps * 3.6,
            track = points,
            pausedS = pausedMs / 1_000.0,
        )
    }

    private fun mean(points: Collection<LatLng>): LatLng =
        LatLng(points.sumOf { it.lat } / points.size, points.sumOf { it.lon } / points.size)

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

/** Reduce una traza a como mucho [maxPoints] puntos tomando uno de cada N, conservando siempre el primero y el último. */
object TraceSimplifier {
    fun simplify(points: List<LatLng>, maxPoints: Int): List<LatLng> {
        require(maxPoints >= 2) { "maxPoints debe ser al menos 2" }
        if (points.size <= maxPoints) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1)
        return (0 until maxPoints).map { i -> points[Math.round(i * step).toInt().coerceAtMost(points.lastIndex)] }
    }
}

/** Estado de un [TripRecorder] guardable ([TripRecorder.snapshot]/[TripRecorder.restore]). */
data class TripRecorderSnapshot(
    val track: List<LatLng>,
    val distanceM: Double,
    val movingTimeMs: Long,
    val maxSpeedMps: Double,
    val pausedMs: Long,
    val firstTimeMs: Long,
    val lastTimeMs: Long,
    val lastPosition: LatLng,
    val anchor: LatLng,
    val paused: Boolean,
)
