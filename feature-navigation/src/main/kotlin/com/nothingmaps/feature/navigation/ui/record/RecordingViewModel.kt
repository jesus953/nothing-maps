package com.nothingmaps.feature.navigation.ui.record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.navigation.record.FinishedRecording
import com.nothingmaps.feature.navigation.record.RecordingSession
import com.nothingmaps.feature.navigation.record.RecordingState
import com.nothingmaps.feature.navigation.record.RecordingStatus
import com.nothingmaps.feature.navigation.trip.TripEndUi
import com.nothingmaps.feature.navigation.trip.toStats
import com.nothingmaps.feature.navigation.trip.toTripElevationUi
import com.nothingmaps.feature.navigation.trip.tripTraceUi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Id de la traza en vivo en el mapa (fuente `routes`). */
private const val LIVE_TRACE_ROUTE_ID = "recording-live"

/**
 * Pantalla de la grabación en curso. [live] mientras se graba; [tripEnd] al terminar (el mismo resumen de la
 * navegación, variante «Ruta terminada», con el recorrido completo encuadrado).
 */
data class RecordingUiState(
    val live: RecordingLiveUi? = null,
    val confirmFinish: Boolean = false,
    val tripEnd: TripEndUi? = null,
)

data class RecordingLiveUi(
    val mode: TravelMode,
    val paused: Boolean,
    val time: String,               // «0:12:31»
    val distance: Pair<String, String>,   // «3,4» «km»
    val speedKmh: Int?,             // velocidad actual suavizada, para el mini velocímetro (0 en pausa)
    val avgSpeed: String,           // media, «16»
    val route: RouteDisplay?,       // traza en vivo con la línea del modo (§5)
    val fix: LocationFix?,
    val headingDeg: Float?,         // brújula: cono del puck
)

sealed interface RecordingEvent {
    data object Pause : RecordingEvent
    data object Resume : RecordingEvent
    data object FinishClicked : RecordingEvent
    data object FinishCancelled : RecordingEvent
    data object FinishConfirmed : RecordingEvent
    data object SummaryClosed : RecordingEvent
    data object Back : RecordingEvent
}

sealed interface RecordingEffect {
    data object Exit : RecordingEffect
}

@HiltViewModel
class RecordingViewModel @Inject constructor(
    private val session: RecordingSession,
    locationProvider: LocationProvider,
) : ViewModel() {

    private val format = FormatUseCase()
    private val confirm = MutableStateFlow(false)
    private val tripEnd = MutableStateFlow<TripEndUi?>(null)
    private var shownFinished: FinishedRecording? = null
    private var elevationJob: Job? = null

    private val ticker: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }

    private val heading: Flow<Float?> = locationProvider.compassHeading()
        .map<Float, Float?> { it }
        .onStart { emit(null) }
        .catch { emit(null) }

    val state: StateFlow<RecordingUiState> =
        combine(session.state, ticker, heading, confirm, tripEnd) { recording, now, heading, confirming, end ->
            RecordingUiState(
                live = if (end == null && recording.active) recording.toLiveUi(now, heading) else null,
                confirmFinish = confirming && end == null && recording.active,
                tripEnd = end,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordingUiState())

    private val _effects = Channel<RecordingEffect>(Channel.BUFFERED)
    val effects: Flow<RecordingEffect> = _effects.receiveAsFlow()

    init {
        // Terminada desde aquí o desde la notificación: el resumen.
        viewModelScope.launch { session.finished.filterNotNull().collect { showSummary(it) } }
        // Sin grabación ni resumen (p. ej. proceso nuevo): fuera. Se lee `finished` en el momento: la sesión lo publica
        // antes de pasar a inactiva, así que «inactiva» nunca llega aquí sin su resumen (revisión, punto 1).
        viewModelScope.launch {
            session.state.collect { recording ->
                val finished = session.finished.value
                when {
                    finished != null -> showSummary(finished)
                    !recording.active && tripEnd.value == null -> _effects.trySend(RecordingEffect.Exit)
                }
            }
        }
    }

    fun onEvent(event: RecordingEvent) {
        when (event) {
            RecordingEvent.Pause -> session.pause()
            RecordingEvent.Resume -> session.resume()
            RecordingEvent.FinishClicked -> confirm.value = true
            RecordingEvent.FinishCancelled -> confirm.value = false
            RecordingEvent.FinishConfirmed -> {
                confirm.value = false
                session.finish()
            }
            RecordingEvent.SummaryClosed -> {
                session.clearFinished()
                _effects.trySend(RecordingEffect.Exit)
            }
            RecordingEvent.Back -> when {
                confirm.value -> confirm.value = false
                tripEnd.value != null -> onEvent(RecordingEvent.SummaryClosed)
                else -> _effects.trySend(RecordingEffect.Exit) // la grabación sigue (servicio y notificación)
            }
        }
    }

    private fun showSummary(finished: FinishedRecording) {
        if (finished === shownFinished) return
        shownFinished = finished
        tripEnd.value = TripEndUi(
            arrived = false,   // sin destino: la variante «Ruta terminada»
            stats = finished.summary.toStats(format),
            trace = tripTraceUi(finished.mode, finished.summary.track),
        )
        val elevation = finished.elevation ?: return
        elevationJob?.cancel()
        elevationJob = viewModelScope.launch {
            // Si falla: la parte de altimetría no aparece (§14, no bloquear).
            val profile = runCatching { elevation.await() }.getOrNull() ?: return@launch
            val ui = profile.toTripElevationUi(format) ?: return@launch
            tripEnd.update { it?.copy(elevation = ui) }
        }
    }

    private fun RecordingState.toLiveUi(now: Long, heading: Float?): RecordingLiveUi = RecordingLiveUi(
        mode = mode,
        paused = status == RecordingStatus.PAUSADA,
        time = format.clockDuration(activeMs(now) / 1_000.0),
        distance = format.distanceParts(distanceM),
        speedKmh = if (status == RecordingStatus.GRABANDO) session.speedAt(now) else 0,
        avgSpeed = format.speed(avgSpeedKmh),
        route = liveTrack.takeIf { it.size >= 2 }?.let {
            RouteDisplay(id = LIVE_TRACE_ROUTE_ID, mode = mode, geometry = it, role = RouteRole.PRINCIPAL)
        },
        fix = lastFix,
        headingDeg = heading,
    )
}
