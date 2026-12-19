package com.nothingmaps.core.map

import com.nothingmaps.core.model.LatLng
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Cámara de un fotograma: lo que se pasa a `MapLibreMap.moveCamera` (padding en px físicos). */
internal data class CameraFrame(
    val target: LatLng,
    val zoom: Double,
    val bearing: Float,
    val pitch: Double,
    val padding: PaddingPx,
)

/** Posición y rumbo del puck o de la flecha que se pintan en un fotograma (suavizados). */
internal data class LeadSample(val position: LatLng, val bearing: Float?)

/** Resultado de un fotograma: qué pintar, dónde poner la cámara (null = no seguir) y si hace falta otro fotograma. */
internal data class FollowFrame(val lead: LeadSample?, val camera: CameraFrame?, val animating: Boolean)

/** Velocidad en m/s hacia el este y el norte. */
internal data class Velocity(val east: Double, val north: Double) {
    val isZero: Boolean get() = east == 0.0 && north == 0.0

    companion object {
        val ZERO = Velocity(0.0, 0.0)

        fun of(speedMps: Double, courseDeg: Double): Velocity {
            val rad = Math.toRadians(courseDeg)
            return Velocity(speedMps * sin(rad), speedMps * cos(rad))
        }
    }
}

/**
 * Pasos puros del suavizado (dt en segundos): persecución exponencial, independiente de los fps (dos pasos de dt/2
 * equivalen a uno de dt), y extrapolación del último fix.
 */
internal object Smoothing {
    private const val M_PER_DEG_LAT = 111_320.0

    /** Fracción del hueco que se cierra en [dtSec] con constante de tiempo [tauSec]. */
    fun alpha(dtSec: Double, tauSec: Double): Double = if (tauSec <= 0.0) 1.0 else 1.0 - exp(-max(dtSec, 0.0) / tauSec)

    fun normalize(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    /** Giro por el camino corto de [from] a [to], en [-180, 180). */
    fun angleDelta(from: Float, to: Float): Float = (((to - from) % 360f) + 540f) % 360f - 180f

    /** Un paso de la persecución del rumbo hacia [target] por el camino angular más corto. */
    fun bearingStep(current: Float, target: Float, dtSec: Double, tauSec: Double): Float =
        normalize(current + angleDelta(current, target) * alpha(dtSec, tauSec).toFloat())

    /**
     * Un paso de muelle críticamente amortiguado (SmoothDamp, Game Programming Gems 4 §1.10) de [current] hacia
     * [target] con velocidad [velocity] (unidades/s): tarda ~[smoothTimeSec] en cerrar el grueso del hueco, arranca y
     * frena sin tirones (la velocidad es continua aunque el objetivo llegue a escalones) y no se pasa del objetivo.
     * [maxSpeed] limita la velocidad (unidades/s). Devuelve el valor y la velocidad nuevos.
     */
    fun smoothDamp(
        current: Double,
        target: Double,
        velocity: Double,
        smoothTimeSec: Double,
        maxSpeed: Double,
        dtSec: Double,
    ): Pair<Double, Double> {
        if (dtSec <= 0.0) return current to velocity
        val smoothTime = max(1e-4, smoothTimeSec)
        val omega = 2.0 / smoothTime
        val x = omega * dtSec
        val decay = 1.0 / (1.0 + x + 0.48 * x * x + 0.235 * x * x * x)
        val maxChange = maxSpeed * smoothTime
        val change = (current - target).coerceIn(-maxChange, maxChange)
        val reachable = current - change
        val temp = (velocity + omega * change) * dtSec
        var newVelocity = (velocity - omega * temp) * decay
        var output = reachable + (change + temp) * decay
        if ((target - current > 0.0) == (output > target)) { // no pasarse del objetivo
            output = target
            newVelocity = 0.0
        }
        return output to newVelocity
    }

    /** [smoothDamp] de un rumbo (grados; velocidad en °/s) por el camino angular más corto. */
    fun bearingDamp(
        current: Float,
        target: Float,
        velocityDegS: Double,
        smoothTimeSec: Double,
        maxDegS: Double,
        dtSec: Double,
    ): Pair<Float, Double> {
        val unwrapped = current + angleDelta(current, target)
        val (value, velocity) = smoothDamp(current.toDouble(), unwrapped.toDouble(), velocityDegS, smoothTimeSec, maxDegS, dtSec)
        return normalize(value.toFloat()) to velocity
    }

    /** Un paso de la persecución de la posición hacia [target]. */
    fun positionStep(current: LatLng, target: LatLng, dtSec: Double, tauSec: Double): LatLng {
        val a = alpha(dtSec, tauSec)
        return LatLng(current.lat + (target.lat - current.lat) * a, current.lon + (target.lon - current.lon) * a)
    }

    /** [from] desplazado [eastM]/[northM] metros (aproximación local: sobra para decenas de metros). */
    fun offset(from: LatLng, eastM: Double, northM: Double): LatLng =
        LatLng(from.lat + northM / M_PER_DEG_LAT, from.lon + eastM / (M_PER_DEG_LAT * cos(Math.toRadians(from.lat))))

    /** Desplazamiento (este, norte) en metros de [from] a [to]. */
    fun displacementM(from: LatLng, to: LatLng): Pair<Double, Double> {
        val east = (to.lon - from.lon) * M_PER_DEG_LAT * cos(Math.toRadians((from.lat + to.lat) / 2.0))
        val north = (to.lat - from.lat) * M_PER_DEG_LAT
        return east to north
    }

    fun distanceM(a: LatLng, b: LatLng): Double {
        val (east, north) = displacementM(a, b)
        return hypot(east, north)
    }

    /**
     * Segundos que se extrapola el último fix a [elapsedSec] de recibirlo: lo transcurrido, con tope [maxPredictSec] y
     * sin pasar de donde se espera el siguiente fix ([fixIntervalSec]). Si ese fix tarda o no llega (túnel, GPS
     * parado), se queda en la última extrapolación: ni sigue de largo ni vuelve atrás al último fix (a 90 km/h eso
     * era un retroceso de ~25 m antes de saltar hacia delante con el fix nuevo).
     */
    fun predictionHorizon(elapsedSec: Double, fixIntervalSec: Double, maxPredictSec: Double): Double {
        val cap = min(maxPredictSec, fixIntervalSec)
        return when {
            elapsedSec <= 0.0 -> 0.0
            elapsedSec <= cap -> elapsedSec
            else -> cap
        }
    }

    fun staleAfter(fixIntervalSec: Double, maxPredictSec: Double): Double =
        min(maxPredictSec, fixIntervalSec) + max(0.5, fixIntervalSec)

    fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    fun lerp(a: LatLng, b: LatLng, t: Double): LatLng = LatLng(lerp(a.lat, b.lat, t), lerp(a.lon, b.lon, t))

    fun lerpAngle(a: Float, b: Float, t: Double): Float = normalize(a + angleDelta(a, b) * t.toFloat())

    fun lerp(a: PaddingPx, b: PaddingPx, t: Double): PaddingPx = PaddingPx(
        lerp(a.left.toDouble(), b.left.toDouble(), t).roundToInt(),
        lerp(a.top.toDouble(), b.top.toDouble(), t).roundToInt(),
        lerp(a.right.toDouble(), b.right.toDouble(), t).roundToInt(),
        lerp(a.bottom.toDouble(), b.bottom.toDouble(), t).roundToInt(),
    )

    fun easeInOut(p: Double): Double = if (p < 0.5) 4 * p * p * p else 1 - (-2 * p + 2).let { it * it * it } / 2

    fun easeOut(p: Double): Double = 1 - (1 - p).let { it * it * it }
}

/**
 * Movimiento continuo del puck/flecha y de la cámara que lo sigue. Parte pura (sin Android): quien llama pone el
 * reloj (ms) y llama a [frame] una vez por fotograma (Choreographer en [NothingMapState]).
 *  - Posición: muelle críticamente amortiguado ([POSITION_SMOOTH_S]) hacia el último fix extrapolado con su velocidad
 *    y rumbo, hasta [MAX_PREDICT_S] y sin pasar del siguiente fix, para no ir un segundo por detrás. Velocidad
 *    continua: la corrección de cada fix nuevo no da acelerones.
 *  - Rumbo que llega a escalones (ruta o GPS, ~1 Hz): muelle críticamente amortiguado ([BEARING_SMOOTH_S], tope
 *    [BEARING_MAX_DEG_S]) que reparte cada giro por todo el intervalo entre fixes: sin escalones y sin pararse entre
 *    un fix y el siguiente. Lo usan la flecha, el cono y la cámara con rumbo arriba (la flecha queda siempre arriba).
 *  - Rumbo continuo (brújula, varias veces por segundo): el cono lo persigue con τ [COMPASS_TAU_S]; la cámara con
 *    rumbo arriba sigue con el muelle lento.
 *  - Cámara en seguimiento: pegada a esa posición y rumbo en el mismo fotograma; los cambios de zoom/inclinación
 *    (velocidad, +/−) se rampan en [easeMs]; al pasar a seguir (recentrar) se funde desde la cámara actual; en el
 *    primer fix, entrada animada desde [INTRO_ZOOM_OUT] niveles más lejos en [introMs].
 *  - Sin nada que mover, `animating = false`: el bucle se para (batería).
 */
internal class FollowAnimator(
    private val easeMs: Long = EASE_MS,
    private val introMs: Long = INTRO_MS,
) {
    var mode: FollowMode = FollowMode.Ninguno
        private set

    // ---- Puck / flecha -------------------------------------------------------------------------
    private var fix: LatLng? = null
    private var fixTime = 0L
    private var fixIntervalSec = MAX_PREDICT_S
    private var velocity = Velocity.ZERO
    private var shownPosition: LatLng? = null
    private var positionVelocity = Velocity.ZERO // del muelle de la posición (no la del fix)
    private var bearingTarget: Float? = null
    private var slowBearing: Float? = null // muelle: flecha/cono con rumbo a escalones y cámara con rumbo arriba
    private var slowBearingVelocity = 0.0 // °/s
    private var fastBearing: Float? = null // brújula: cono
    private var bearingChangedAt: Long? = null
    private var bearingContinuous = false // el rumbo llega varias veces por segundo (brújula)
    private var introFrom: CameraFrame? = null // cámara colocada al llegar el primer fix (entrada desde ella)
    private var blendMs = easeMs // duración del fundido de posición/rumbo (recentrar: easeMs; entrada: introMs)
    private var lastStep: Long? = null // null = bucle parado: el primer paso al volver va con dt = 0

    val hasLead: Boolean get() = fix != null

    // ---- Cámara ----------------------------------------------------------------------------------
    private data class CamParams(val zoom: Double, val pitch: Double, val focalY: Float)

    private var introPending = false
    private var paramsFrom: CamParams? = null
    private var paramsStart = 0L
    private var paramsDuration = 0L
    private var paramsEaseOut = false
    private var blendFrom: CameraFrame? = null
    private var blendStart = 0L
    private var lastCameraBearing = 0f
    private var shownParams: CamParams? = null // zoom/inclinación/foco que se ven (muelle fuera de rampas)
    private var paramsVelocity = CamParams(0.0, 0.0, 0f) // por segundo

    /**
     * Nuevo puck/flecha. [speedMps]/[courseDeg]: velocidad y rumbo de marcha del fix si los trae; si no, se estiman
     * con el fix anterior. Solo cambia el objetivo: el movimiento lo hace [frame].
     */
    /** [current]: la cámara que se ve al llegar el PRIMER fix (si ya estaba colocada); la entrada se funde desde ella. */
    fun onLead(position: LatLng, bearing: Float?, speedMps: Float?, courseDeg: Float?, now: Long, current: CameraFrame? = null) {
        val previous = fix
        if (previous == null) {
            fix = position
            fixTime = now
            velocity = Velocity.ZERO
            shownPosition = position
            positionVelocity = Velocity.ZERO
            bearingTarget = bearing?.let(Smoothing::normalize)
            slowBearing = bearingTarget
            slowBearingVelocity = 0.0
            fastBearing = bearingTarget
            bearingChangedAt = now
            if (mode != FollowMode.Ninguno) {
                introPending = true
                introFrom = current
            }
            return
        }
        if (position != previous) {
            val dtSec = (now - fixTime) / 1000.0
            velocity = estimateVelocity(previous, position, dtSec, speedMps, courseDeg)
            if (dtSec in MIN_FIX_INTERVAL_S..MAX_FIX_INTERVAL_S) fixIntervalSec = dtSec
            fix = position
            fixTime = now
            val shown = shownPosition
            if (shown == null || Smoothing.distanceM(shown, position) > SNAP_M) {
                shownPosition = position
                positionVelocity = Velocity.ZERO
            }
        } else if (speedMps != null && speedMps < MIN_SPEED_MPS) {
            velocity = Velocity.ZERO // mismo sitio y parado: deja de extrapolar ya
        }
        val b = bearing?.let(Smoothing::normalize)
        if (b != bearingTarget) {
            val last = bearingChangedAt
            // Brújula: varios cambios por segundo. Ruta o GPS: uno por fix.
            if (b != null && last != null) bearingContinuous = (now - last) / 1000.0 <= CONTINUOUS_BEARING_S
            bearingChangedAt = now
        }
        bearingTarget = b
        if (b == null) {
            slowBearing = null
            fastBearing = null
            slowBearingVelocity = 0.0
        } else {
            if (slowBearing == null) slowBearing = b
            if (fastBearing == null) fastBearing = b
        }
    }

    /**
     * Cambia el modo de seguimiento. [current] es la cámara que se ve ahora (para fundir desde ella al empezar a
     * seguir) o null si todavía no hay cámara colocada. Devuelve false si el modo no cambia (hay pantallas que lo
     * piden en cada fix).
     *
     * [intro]: empezar a seguir como la entrada en la navegación (fundido de [introMs] con frenada al final) en vez del
     * recentrado de [easeMs]. Es lo que hace el coche al pasar de la ruta entera (vista previa, encuadre de entrada)
     * a la flecha: el puck ya existe, así que no hay «primer fix» que dispare la entrada animada.
     */
    fun setMode(newMode: FollowMode, current: CameraFrame?, now: Long, intro: Boolean = false): Boolean {
        val old = mode
        if (newMode == old) return false
        mode = newMode
        if (newMode == FollowMode.Ninguno) {
            introPending = false
            introFrom = null
            blendFrom = null
            paramsFrom = null
            return true
        }
        if (introPending) return true // la entrada animada arrancará con el modo nuevo
        if (fix == null) {
            blendFrom = null
            paramsFrom = null
            return true // la entrada animada llega con el primer fix
        }
        if (current == null) {
            introPending = true
            introFrom = null // la pone [frame] con la cámara que haya cuando se coloque (needsIntroOrigin)
            blendFrom = null
            paramsFrom = null
            return true
        }
        val target = paramsOf(newMode)!!
        if (old != FollowMode.Ninguno && old::class == newMode::class) {
            // Mismo tipo (zoom por velocidad, +/−): el muelle de zoom/inclinación/foco va al objetivo nuevo sin
            // reiniciar nada (una rampa que vuelve a empezar con cada km/h hace que el zoom «respire»). Si hay una
            // rampa en marcha (entrada, recentrar), acaba en el objetivo nuevo.
            return true
        }
        // Empezar a seguir (recentrar) o cambiar de tipo: fundido desde la cámara que se ve.
        val duration = if (intro) introMs else easeMs
        blendFrom = current
        blendStart = now
        blendMs = duration
        paramsFrom = CamParams(current.zoom, current.pitch, target.focalY)
        lastCameraBearing = current.bearing
        paramsStart = now
        paramsDuration = duration
        paramsEaseOut = intro
        return true
    }

    /**
     * Hay una entrada animada pendiente sin cámara de partida (el primer fix o el modo llegaron antes de colocar la
     * cámara): quien pinta debe pasar a [frame] la cámara colocada en ese momento, si ya la hay.
     */
    val needsIntroOrigin: Boolean get() = introPending && introFrom == null

    /**
     * Un fotograma en [now]: avanza el suavizado y calcula la cámara con el padding del foco para [viewHeightPx].
     * [placed]: la cámara colocada ahora mismo, solo si [needsIntroOrigin] (p. ej. el encuadre de la ruta que estaba
     * pendiente de tener mapa y se acaba de aplicar): la entrada se funde desde ella en vez de venir de lejos.
     */
    fun frame(now: Long, content: PaddingPx, viewHeightPx: Int, placed: CameraFrame? = null): FollowFrame {
        val dtSec = lastStep?.let { ((now - it) / 1000.0).coerceIn(0.0, MAX_DT_S) } ?: 0.0
        lastStep = now
        if (placed != null && needsIntroOrigin) introFrom = placed
        val lead = stepLead(now, dtSec)
        val camera = lead?.let { cameraFor(now, dtSec, it, content, viewHeightPx) }
        val animating = leadMoving(now) || cameraRamping(now)
        if (!animating) lastStep = null
        return FollowFrame(lead, camera, animating)
    }

    /** Hay algo en marcha (o pendiente): el bucle debe seguir pidiendo fotogramas. */
    fun isAnimating(now: Long): Boolean = leadMoving(now) || cameraRamping(now)

    // ---- Puck / flecha -------------------------------------------------------------------------

    private fun estimateVelocity(from: LatLng, to: LatLng, dtSec: Double, speedMps: Float?, courseDeg: Float?): Velocity {
        val speed = speedMps?.toDouble()
        if (speed != null && speed < MIN_SPEED_MPS) return Velocity.ZERO
        if (speed != null && courseDeg != null) return Velocity.of(min(speed, MAX_SPEED_MPS), courseDeg.toDouble())
        if (dtSec !in MIN_FIX_INTERVAL_S..MAX_FIX_INTERVAL_S) return Velocity.ZERO
        val (east, north) = Smoothing.displacementM(from, to)
        val distance = hypot(east, north)
        if (distance <= 0.0) return Velocity.ZERO
        val v = speed ?: (distance / dtSec)
        if (v < MIN_SPEED_MPS || v > MAX_SPEED_MPS) return Velocity.ZERO
        return Velocity(east / distance * v, north / distance * v)
    }

    private fun predictedTarget(now: Long): LatLng? {
        val fix = fix ?: return null
        if (velocity.isZero) return fix
        val horizon = Smoothing.predictionHorizon((now - fixTime) / 1000.0, fixIntervalSec, MAX_PREDICT_S)
        return Smoothing.offset(fix, velocity.east * horizon, velocity.north * horizon)
    }

    private fun stepLead(now: Long, dtSec: Double): LeadSample? {
        val target = predictedTarget(now) ?: return null
        val position = stepPosition(shownPosition ?: target, target, dtSec)
        shownPosition = position
        val bTarget = bearingTarget
        if (bTarget != null) {
            slowBearing?.let { current ->
                val (value, speed) = Smoothing.bearingDamp(
                    current, bTarget, slowBearingVelocity, BEARING_SMOOTH_S, BEARING_MAX_DEG_S, dtSec,
                )
                slowBearing = value
                slowBearingVelocity = speed
            }
            fastBearing = fastBearing?.let { Smoothing.bearingStep(it, bTarget, dtSec, COMPASS_TAU_S) }
        }
        val bearing = if (bearingContinuous) fastBearing else slowBearing
        return LeadSample(position, bearing)
    }

    /** Muelle de la posición, en metros locales (este, norte), hacia [target]. */
    private fun stepPosition(shown: LatLng, target: LatLng, dtSec: Double): LatLng {
        val (east, north) = Smoothing.displacementM(shown, target)
        val (dEast, vEast) = Smoothing.smoothDamp(
            0.0, east, positionVelocity.east, POSITION_SMOOTH_S, MAX_POSITION_SPEED_MPS, dtSec,
        )
        val (dNorth, vNorth) = Smoothing.smoothDamp(
            0.0, north, positionVelocity.north, POSITION_SMOOTH_S, MAX_POSITION_SPEED_MPS, dtSec,
        )
        positionVelocity = Velocity(vEast, vNorth)
        return Smoothing.offset(shown, dEast, dNorth)
    }

    private fun leadMoving(now: Long): Boolean {
        val target = predictedTarget(now) ?: return false
        val shown = shownPosition ?: return false
        val elapsed = (now - fixTime) / 1000.0
        val predicting = !velocity.isZero && elapsed <= Smoothing.staleAfter(fixIntervalSec, MAX_PREDICT_S) + STALE_MARGIN_S
        val far = Smoothing.distanceM(shown, target) > EPS_M ||
            hypot(positionVelocity.east, positionVelocity.north) > EPS_MPS
        val bTarget = bearingTarget
        val slow = slowBearing
        val fast = fastBearing
        val turning = bTarget != null && (
            (slow != null && (abs(Smoothing.angleDelta(slow, bTarget)) > EPS_DEG || abs(slowBearingVelocity) > EPS_DEG_S)) ||
                (fast != null && abs(Smoothing.angleDelta(fast, bTarget)) > EPS_DEG)
            )
        return predicting || far || turning
    }

    // ---- Cámara ----------------------------------------------------------------------------------

    private fun paramsOf(mode: FollowMode): CamParams? = when (mode) {
        is FollowMode.NorteArriba -> CamParams(mode.zoom, 0.0, 0.5f)
        is FollowMode.RumboArriba -> CamParams(mode.zoom, mode.pitch, mode.focalY)
        FollowMode.Ninguno -> null
    }

    private fun paramsAt(now: Long, forMode: FollowMode): CamParams? {
        val target = paramsOf(forMode) ?: return null
        val from = paramsFrom ?: return target
        val p = progress(paramsStart, paramsDuration, now)
        if (p >= 1.0) return target
        val e = if (paramsEaseOut) Smoothing.easeOut(p) else Smoothing.easeInOut(p)
        return CamParams(
            Smoothing.lerp(from.zoom, target.zoom, e),
            Smoothing.lerp(from.pitch, target.pitch, e),
            Smoothing.lerp(from.focalY.toDouble(), target.focalY.toDouble(), e).toFloat(),
        )
    }

    private fun cameraFor(now: Long, dtSec: Double, lead: LeadSample, content: PaddingPx, viewHeightPx: Int): CameraFrame? {
        val mode = mode
        val target = paramsOf(mode) ?: return null
        if (introPending) {
            introPending = false
            val placed = introFrom
            introFrom = null
            paramsStart = now
            paramsDuration = introMs
            paramsEaseOut = true
            if (placed != null) {
                // Ya había cámara (p. ej. la ruta entera al entrar en la navegación): se funde desde ella en lugar de
                // saltar a la posición alejada INTRO_ZOOM_OUT niveles (se veía el corte, vídeo del 7-oct).
                paramsFrom = CamParams(placed.zoom, placed.pitch, target.focalY)
                blendFrom = placed
                blendStart = now
                blendMs = introMs
                lastCameraBearing = placed.bearing
            } else {
                paramsFrom = CamParams(target.zoom - INTRO_ZOOM_OUT, 0.0, target.focalY)
                blendFrom = null
            }
        }
        val params = stepParams(now, dtSec, mode, target)
        var position = lead.position
        var bearing = when (mode) {
            is FollowMode.RumboArriba -> slowBearing ?: lastCameraBearing
            else -> 0f
        }
        var padding = CameraFocus.padding(content, viewHeightPx, params.focalY)
        val from = blendFrom
        if (from != null) {
            val p = progress(blendStart, blendMs, now)
            if (p >= 1.0) {
                blendFrom = null
            } else {
                val w = Smoothing.easeInOut(p)
                position = Smoothing.lerp(from.target, position, w)
                bearing = Smoothing.lerpAngle(from.bearing, bearing, w)
                padding = Smoothing.lerp(from.padding, padding, w)
            }
        }
        lastCameraBearing = bearing
        return CameraFrame(position, params.zoom, bearing, params.pitch, padding)
    }

    /**
     * Zoom/inclinación/foco de este fotograma: la rampa temporizada mientras dura (entrada animada, recentrar, cambio de
     * tipo); fuera de ella, un muelle hacia el objetivo del modo, que absorbe los cambios de zoom por velocidad y los
     * +/− con velocidad continua.
     */
    private fun stepParams(now: Long, dtSec: Double, mode: FollowMode, target: CamParams): CamParams {
        val shown = shownParams
        if (rampActive(now) || shown == null) {
            val ramp = paramsAt(now, mode) ?: target
            if (shown != null && dtSec > 0.0) {
                paramsVelocity = CamParams(
                    (ramp.zoom - shown.zoom) / dtSec,
                    (ramp.pitch - shown.pitch) / dtSec,
                    ((ramp.focalY - shown.focalY) / dtSec).toFloat(),
                )
            }
            shownParams = ramp
            return ramp
        }
        val (zoom, vZoom) = Smoothing.smoothDamp(shown.zoom, target.zoom, paramsVelocity.zoom, PARAMS_SMOOTH_S, 1e3, dtSec)
        val (pitch, vPitch) = Smoothing.smoothDamp(shown.pitch, target.pitch, paramsVelocity.pitch, PARAMS_SMOOTH_S, 1e4, dtSec)
        val (focal, vFocal) = Smoothing.smoothDamp(
            shown.focalY.toDouble(), target.focalY.toDouble(), paramsVelocity.focalY.toDouble(), PARAMS_SMOOTH_S, 1e2, dtSec,
        )
        var next = CamParams(zoom, pitch, focal.toFloat())
        var velocity = CamParams(vZoom, vPitch, vFocal.toFloat())
        if (settled(next, velocity, target)) {
            next = target
            velocity = CamParams(0.0, 0.0, 0f)
        }
        shownParams = next
        paramsVelocity = velocity
        return next
    }

    private fun settled(p: CamParams, v: CamParams, target: CamParams): Boolean =
        abs(p.zoom - target.zoom) < EPS_ZOOM && abs(p.pitch - target.pitch) < EPS_PITCH &&
            abs(p.focalY - target.focalY) < EPS_FOCAL && abs(v.zoom) < EPS_ZOOM && abs(v.pitch) < EPS_PITCH &&
            abs(v.focalY) < EPS_FOCAL

    private fun rampActive(now: Long): Boolean = paramsFrom != null && progress(paramsStart, paramsDuration, now) < 1.0

    private fun cameraRamping(now: Long): Boolean {
        if (mode == FollowMode.Ninguno) return false
        if (introPending) return fix != null
        val blending = blendFrom != null && progress(blendStart, blendMs, now) < 1.0
        val target = paramsOf(mode)
        val shown = shownParams
        val settling = target != null && shown != null && !settled(shown, paramsVelocity, target)
        return blending || rampActive(now) || settling
    }

    private fun progress(start: Long, duration: Long, now: Long): Double =
        if (duration <= 0L) 1.0 else ((now - start).toDouble() / duration).coerceIn(0.0, 1.0)

    internal companion object {
        const val POSITION_SMOOTH_S = 0.3
        const val BEARING_SMOOTH_S = 0.9
        const val BEARING_MAX_DEG_S = 120.0
        const val COMPASS_TAU_S = 0.15
        const val CONTINUOUS_BEARING_S = 0.3 // cambios de rumbo más seguidos que esto = brújula
        private const val MAX_POSITION_SPEED_MPS = 400.0
        const val MAX_PREDICT_S = 1.2
        const val EASE_MS = 750L
        const val INTRO_MS = 1400L
        const val INTRO_ZOOM_OUT = 4.0
        private const val MAX_DT_S = 0.1 // tras un tirón del hilo principal, no se salta de golpe
        private const val MIN_FIX_INTERVAL_S = 0.2
        private const val MAX_FIX_INTERVAL_S = 3.0
        private const val MIN_SPEED_MPS = 0.5 // por debajo, ruido del GPS parado: no se extrapola
        private const val MAX_SPEED_MPS = 70.0
        private const val SNAP_M = 500.0 // salto de fix (simulación, GPS recuperado): se coloca sin deslizar
        private const val EPS_M = 0.02
        private const val EPS_DEG = 0.05f
        private const val EPS_DEG_S = 0.1
        const val PARAMS_SMOOTH_S = 0.5 // muelle de zoom/inclinación/foco al cambiar la velocidad o con +/−
        private const val EPS_ZOOM = 2e-3
        private const val EPS_PITCH = 1e-2
        private const val EPS_FOCAL = 1e-4f
        private const val EPS_MPS = 0.01
        private const val STALE_MARGIN_S = 0.05
    }
}
