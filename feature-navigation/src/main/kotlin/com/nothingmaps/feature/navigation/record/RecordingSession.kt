package com.nothingmaps.feature.navigation.record

import com.nothingmaps.core.domain.navigation.SpeedSmoother
import com.nothingmaps.core.domain.navigation.TraceSimplifier
import com.nothingmaps.core.domain.navigation.TripRecorder
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.domain.trips.toSavedTrip
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.navigation.trip.TripArchiver
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RecordingStatus { INACTIVA, GRABANDO, PAUSADA }

/**
 * Grabación libre en curso (sin destino ni ruta). [activeMs] cuenta con el reloj de pared y sin las pausas, para que
 * el cronómetro avance cada segundo aunque no lleguen fixes; distancia y velocidades salen del [TripRecorder].
 * [liveTrack] es la traza para pintar en vivo (reducida si es muy larga: ver [liveTrackOf]).
 */
data class RecordingState(
    val status: RecordingStatus = RecordingStatus.INACTIVA,
    val mode: TravelMode = TravelMode.BICI,
    val startedAtMs: Long = 0L,
    val activeBeforeMs: Long = 0L,        // tiempo activo acumulado antes del tramo actual
    val runningSinceMs: Long? = null,     // inicio del tramo actual; null en pausa o inactiva
    val distanceM: Double = 0.0,
    val speedKmh: Int? = null,            // velocidad actual suavizada (mini velocímetro, [SpeedSmoother])
    val avgSpeedKmh: Double = 0.0,
    val liveTrack: List<LatLng> = emptyList(),
    val lastFix: LocationFix? = null,
) {
    val active: Boolean get() = status != RecordingStatus.INACTIVA

    fun activeMs(nowMs: Long): Long = activeBeforeMs + (runningSinceMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L)
}

/**
 * Recorrido libre terminado. [trip] es lo guardado en el historial (null si no dio para una traza de 2 puntos);
 * [elevation] llega después (bici y a pie), como en el resumen de la navegación.
 */
data class FinishedRecording(
    val mode: TravelMode,
    val summary: TripSummary,
    val activeS: Double,
    val trip: SavedTrip?,
    val elevation: Deferred<ElevationProfile?>?,
)

/** Arranca y para el servicio en primer plano de la grabación (Android en la app; falso en los tests). */
interface RecordingServiceLauncher {
    fun start()
    fun stop()
}

/**
 * Sesión de grabación libre (pestaña «Rutas»), una sola a la vez y compartida entre [RecordingService] (que le pasa
 * cada fix con [onFix]), la pantalla y la notificación. Al terminar guarda el viaje en el historial con
 * [TripArchiver] (altimetría incluida cuando llega) y deja el resultado en [finished] para el resumen, que es el
 * mismo de la navegación («Ruta terminada»). Thread-safe: el servicio llama desde `Dispatchers.Default`.
 *
 * Red de seguridad (revisión): cada [CHECKPOINT_INTERVAL_MS] y al pausar o reanudar guarda la grabación en disco
 * ([RecordingCheckpointStore]); si el sistema mata el proceso, al volver a abrir la app [recoverable] la ofrece para
 * seguir ([recover]), terminarla y guardarla ([finishRecovered]) o descartarla ([discardRecovered]).
 */
@Singleton
class RecordingSession(
    private val launcher: RecordingServiceLauncher,
    private val archive: (SavedTrip, List<LatLng>, Boolean) -> Deferred<ElevationProfile?>?,
    private val clock: () -> Long,
    private val checkpoints: RecordingCheckpointStore? = null,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    @Inject
    constructor(launcher: RecordingServiceLauncher, archiver: TripArchiver, checkpoints: RecordingCheckpointStore) :
        this(launcher, { trip, track, withElevation -> archiver.archive(trip, track, withElevation) }, System::currentTimeMillis, checkpoints)

    private val lock = Any()
    private val recorder = TripRecorder()
    private val smoother = SpeedSmoother()
    private var lastCheckpointMs = 0L

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val _finished = MutableStateFlow<FinishedRecording?>(null)
    val finished: StateFlow<FinishedRecording?> = _finished.asStateFlow()

    /** Grabación interrumpida (proceso muerto) que se puede recuperar; null si no hay. */
    private val _recoverable = MutableStateFlow(checkpoints?.load())
    val recoverable: StateFlow<RecordingCheckpoint?> = _recoverable.asStateFlow()

    /** Empieza a grabar en [mode]. false si ya hay una grabación en curso. */
    fun start(mode: TravelMode): Boolean = synchronized(lock) {
        if (_state.value.active) return false
        recorder.reset()
        smoother.reset()
        val now = clock()
        _recoverable.value = null
        _finished.value = null
        _state.value = RecordingState(status = RecordingStatus.GRABANDO, mode = mode, startedAtMs = now, runningSinceMs = now)
        checkpoint(now)
        launcher.start()
        true
    }

    fun onFix(fix: LocationFix) {
        synchronized(lock) {
            val current = _state.value
            if (!current.active) return
            val now = clock()
            val speed = smoother.add(fix, now)
            if (current.status == RecordingStatus.PAUSADA) {
                _state.value = current.copy(lastFix = fix, speedKmh = speed)
                return
            }
            recorder.add(fix)
            val summary = recorder.summary()
            _state.value = current.copy(
                lastFix = fix,
                speedKmh = speed,
                distanceM = summary.distanceM,
                avgSpeedKmh = summary.avgSpeedKmh,
                liveTrack = liveTrackOf(summary.track),
            )
            if (now - lastCheckpointMs >= CHECKPOINT_INTERVAL_MS) checkpoint(now)
        }
    }

    /** Velocidad para el mini velocímetro en [nowMs]: null si el último fix tiene más de 3 s. */
    fun speedAt(nowMs: Long = clock()): Int? = synchronized(lock) { smoother.valueAt(nowMs) }

    fun pause() {
        synchronized(lock) {
            val current = _state.value
            if (current.status != RecordingStatus.GRABANDO) return
            recorder.pause()
            val now = clock()
            val summary = recorder.summary() // la pausa cierra el tramo hasta el último fix
            _state.value = current.copy(
                status = RecordingStatus.PAUSADA,
                activeBeforeMs = current.activeMs(now),
                runningSinceMs = null,
                distanceM = summary.distanceM,
                liveTrack = liveTrackOf(summary.track),
            )
            checkpoint(now)
        }
    }

    fun resume() {
        synchronized(lock) {
            val current = _state.value
            if (current.status != RecordingStatus.PAUSADA) return
            recorder.resume()
            val now = clock()
            _state.value = current.copy(status = RecordingStatus.GRABANDO, runningSinceMs = now)
            checkpoint(now)
        }
    }

    /**
     * Termina, para el servicio, guarda en el historial y deja el resumen en [finished]. Sin grabación: lo último.
     * [finished] se publica ANTES de pasar el estado a inactiva: quien vea la sesión inactiva ya tiene el resumen
     * (revisión: la pantalla salía sin enseñar «Ruta terminada»).
     */
    fun finish(): FinishedRecording? = finishInternal(stopService = true)

    /** Sigue la grabación interrumpida (en pausa si lo estaba). false si no hay nada que recuperar o ya se graba. */
    fun recover(): Boolean = synchronized(lock) {
        if (!restoreLocked()) return false
        launcher.start()
        true
    }

    /** Termina la grabación interrumpida sin volver a grabar: la guarda y deja su resumen en [finished]. */
    fun finishRecovered(): FinishedRecording? = synchronized(lock) {
        if (!restoreLocked()) return null
        finishInternal(stopService = false)
    }

    fun discardRecovered() {
        synchronized(lock) {
            _recoverable.value = null
            if (!_state.value.active) checkpoints?.clear()
        }
    }

    /** El usuario cerró el resumen. */
    fun clearFinished() {
        _finished.value = null
    }

    /**
     * El servicio murió sin que se terminara la grabación (p. ej. sin permiso al subir a primer plano): se cierra
     * con lo que haya, como «Terminar».
     */
    internal fun onServiceDestroyed() {
        if (_state.value.active) finish()
    }

    private fun finishInternal(stopService: Boolean): FinishedRecording? = synchronized(lock) {
        val current = _state.value
        if (!current.active) return _finished.value
        val now = clock()
        val activeS = current.activeMs(now) / 1_000.0
        val summary = recorder.summary()
        val trip = if (summary.track.size >= 2) {
            summary.toSavedTrip(
                id = newId(),
                mode = current.mode,
                endedAtMs = now,
                arrived = false,
                destinationName = null,
            ).copy(startedAtMs = current.startedAtMs, elapsedS = activeS)
        } else {
            null
        }
        val elevation = trip?.let { archive(it, summary.track, current.mode != TravelMode.COCHE) }
        val result = FinishedRecording(current.mode, summary, activeS, trip, elevation)
        _finished.value = result                           // primero el resumen…
        _state.value = RecordingState(mode = current.mode) // …y luego «inactiva»
        checkpoints?.clear()
        if (stopService) launcher.stop()
        result
    }

    /** Pasa la grabación de [recoverable] a la sesión (sin servicio). Con el candado cogido. */
    private fun restoreLocked(): Boolean {
        if (_state.value.active) return false
        val saved = _recoverable.value ?: return false
        recorder.reset()
        smoother.reset()
        saved.recorder?.let(recorder::restore)
        if (saved.paused) recorder.pause()
        val now = clock()
        val summary = recorder.summary()
        _recoverable.value = null
        _finished.value = null
        _state.value = RecordingState(
            status = if (saved.paused) RecordingStatus.PAUSADA else RecordingStatus.GRABANDO,
            mode = saved.mode,
            startedAtMs = saved.startedAtMs,
            activeBeforeMs = saved.activeMs,
            runningSinceMs = if (saved.paused) null else now,
            distanceM = summary.distanceM,
            avgSpeedKmh = summary.avgSpeedKmh,
            liveTrack = liveTrackOf(summary.track),
        )
        checkpoint(now)
        return true
    }

    private fun checkpoint(now: Long) {
        val store = checkpoints ?: return
        val current = _state.value
        if (!current.active) return
        lastCheckpointMs = now
        store.save(
            RecordingCheckpoint(
                mode = current.mode,
                startedAtMs = current.startedAtMs,
                activeMs = current.activeMs(now),
                paused = current.status == RecordingStatus.PAUSADA,
                savedAtMs = now,
                recorder = recorder.snapshot(),
            ),
        )
    }

    companion object {
        /** Cada cuánto se guarda la grabación en disco mientras se graba. */
        const val CHECKPOINT_INTERVAL_MS = 30_000L
    }
}

/** Puntos a partir de los que la traza en vivo se reduce (el resumen y el historial la guardan entera). */
internal const val LIVE_TRACK_MAX_POINTS = 3_000
private const val LIVE_TRACK_FULL_TAIL = 1_000

/**
 * Traza para pintar en vivo: entera hasta [LIVE_TRACK_MAX_POINTS]; más larga, los últimos 1000 puntos enteros (lo que
 * se ve siguiendo al usuario) y lo anterior reducido, para no reconstruir una línea de decenas de miles de puntos
 * cada segundo.
 */
internal fun liveTrackOf(track: List<LatLng>): List<LatLng> {
    if (track.size <= LIVE_TRACK_MAX_POINTS) return track
    val head = track.subList(0, track.size - LIVE_TRACK_FULL_TAIL)
    val tail = track.subList(track.size - LIVE_TRACK_FULL_TAIL, track.size)
    return TraceSimplifier.simplify(head, LIVE_TRACK_MAX_POINTS - LIVE_TRACK_FULL_TAIL) + tail
}
