package com.nothingmaps.feature.navigation.ui.record

import com.nothingmaps.core.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.feature.navigation.record.RecordingSession
import com.nothingmaps.feature.navigation.record.RecordingStatus
import com.nothingmaps.feature.navigation.trip.TripRowUi
import com.nothingmaps.feature.navigation.trip.defaultTripTitle
import com.nothingmaps.feature.navigation.trip.toRowUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pestaña «Rutas»: grabar un recorrido libre y la lista del historial. */
data class RecordUiState(
    val trips: List<TripRowUi> = emptyList(),
    val tripsLoaded: Boolean = false,
    val recordingMode: TravelMode? = null,     // grabación en curso (null si no hay)
    val recordingPaused: Boolean = false,
    val recordingTime: String = "",
    val navigationActive: Boolean = false,     // con navegación en curso no se puede grabar (una sesión a la vez)
    val recovery: RecoveryUi? = null,          // grabación interrumpida (proceso muerto) que se puede recuperar
    val tripMenu: TripMenuUi? = null,          // hoja de la pulsación larga en un recorrido (G.6, opción A)
    val nameDialog: TripNameDialogUi? = null,  // diálogo «Ponerle nombre» (G.6)
    val undo: UndoUi? = null,                  // «Recorrido borrado · DESHACER» (5 s)
)

/** Hoja de opciones de un recorrido: su fila tal cual (con `saved` si ya es una ruta guardada con nombre). */
data class TripMenuUi(val row: TripRowUi)

/** Diálogo del nombre: [initialName] es el nombre que ya tenía o, si no, el título de la fila, para editarlo. */
data class TripNameDialogUi(val tripId: String, val initialName: String, val renaming: Boolean)

/** Grabación interrumpida: «Ruta en bici · 0:42:10 · 12,3 km». */
data class RecoveryUi(val mode: TravelMode, val title: String, val detail: String)

sealed interface RecordEvent {
    data class Start(val mode: TravelMode) : RecordEvent   // ya con el permiso de ubicación concedido
    data object OpenRecording : RecordEvent
    data class OpenTrip(val id: String) : RecordEvent
    data object RecoverContinue : RecordEvent           // ya con el permiso de ubicación concedido
    data object RecoverFinish : RecordEvent
    data object RecoverDiscard : RecordEvent
    // G.6 (opción A): pulsación larga en un recorrido de la lista.
    data class TripLongPressed(val id: String) : RecordEvent
    data object TripMenuDismissed : RecordEvent
    data object NameClicked : RecordEvent                   // «Ponerle nombre» / «Cambiar nombre»
    data class NameConfirmed(val name: String) : RecordEvent
    data object NameDialogDismissed : RecordEvent
    data object UnsaveClicked : RecordEvent                 // «Quitar de guardadas» (sigue en el historial)
    data object DeleteClicked : RecordEvent
    /** Fila deslizada a la izquierda: se borra igual que con «Borrar» del menú (con DESHACER). */
    data class TripSwiped(val id: String) : RecordEvent
    data object UndoClicked : RecordEvent
}

sealed interface RecordEffect {
    data object OpenRecording : RecordEffect
    data class OpenTrip(val id: String) : RecordEffect
}

@HiltViewModel
class RecordViewModel @Inject constructor(
    private val session: RecordingSession,
    private val history: TripHistoryRepository,
    private val navigation: NavigationSessionController,
) : ViewModel() {

    private val format = FormatUseCase()
    private val zone: ZoneId = ZoneId.systemDefault()

    // Solo corre con una grabación en curso: sin ella no hay cronómetro que refrescar cada segundo.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ticker: Flow<Long> = session.state.map { it.active }.distinctUntilChanged().flatMapLatest { active ->
        if (!active) {
            flowOf(0L)
        } else {
            flow {
                while (true) {
                    emit(System.currentTimeMillis())
                    delay(1_000)
                }
            }
        }
    }

    /** Hoja, diálogo y píldora de deshacer de G.6: estado propio de la pantalla, fuera del repositorio. */
    private data class Overlay(val menu: TripMenuUi? = null, val dialog: TripNameDialogUi? = null, val undo: UndoUi? = null)
    private val overlay = MutableStateFlow(Overlay())

    private var deletedTrip: SavedTrip? = null
    private var undoJob: Job? = null

    private val rows: Flow<List<TripRowUi>?> = history.trips()
        .map<List<com.nothingmaps.core.model.SavedTrip>, List<TripRowUi>?> { trips -> trips.map { it.toRowUi(format, zone) } }
        .onStart { emit(null) }
        .catch { emit(emptyList()) }

    private val rowsAndOverlay: Flow<Pair<List<TripRowUi>?, Overlay>> = combine(rows, overlay) { trips, over ->
        // La hoja sigue a su fila (el título cambia al ponerle nombre); si el viaje desaparece, se cierra sola.
        val menu = over.menu?.let { open ->
            if (trips == null) open else trips.firstOrNull { it.id == open.row.id }?.let(::TripMenuUi)
        }
        trips to over.copy(menu = menu)
    }

    val state: StateFlow<RecordUiState> =
        combine(rowsAndOverlay, session.state, navigation.isActive, ticker, session.recoverable) { (trips, over), recording, navActive, now, recoverable ->
            RecordUiState(
                trips = trips.orEmpty(),
                tripsLoaded = trips != null,
                recordingMode = recording.mode.takeIf { recording.active },
                recordingPaused = recording.status == RecordingStatus.PAUSADA,
                recordingTime = if (recording.active) format.clockDuration(recording.activeMs(now) / 1_000.0) else "",
                navigationActive = navActive,
                recovery = recoverable?.takeIf { !recording.active }?.let { saved ->
                    RecoveryUi(
                        mode = saved.mode,
                        title = defaultTripTitle(saved.mode),
                        detail = "${format.clockDuration(saved.activeMs / 1_000.0)} · ${format.distance(saved.distanceM)}",
                    )
                },
                tripMenu = over.menu,
                nameDialog = over.dialog,
                undo = over.undo,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordUiState())

    private val _effects = Channel<RecordEffect>(Channel.BUFFERED)
    val effects: Flow<RecordEffect> = _effects.receiveAsFlow()

    fun onEvent(event: RecordEvent) {
        when (event) {
            is RecordEvent.Start -> {
                if (navigation.isActive.value) return
                // Si ya hay una grabación (p. ej. doble toque), se vuelve a ella en vez de empezar otra.
                session.start(event.mode)
                _effects.trySend(RecordEffect.OpenRecording)
            }
            RecordEvent.OpenRecording -> _effects.trySend(RecordEffect.OpenRecording)
            RecordEvent.RecoverContinue -> {
                if (navigation.isActive.value) return
                if (session.recover()) _effects.trySend(RecordEffect.OpenRecording)
            }
            // Se guarda y se enseña su resumen en la pantalla de la grabación.
            RecordEvent.RecoverFinish -> if (session.finishRecovered() != null) _effects.trySend(RecordEffect.OpenRecording)
            RecordEvent.RecoverDiscard -> session.discardRecovered()
            is RecordEvent.OpenTrip -> _effects.trySend(RecordEffect.OpenTrip(event.id))
            is RecordEvent.TripLongPressed -> {
                val row = state.value.trips.firstOrNull { it.id == event.id } ?: return
                overlay.update { it.copy(menu = TripMenuUi(row), dialog = null) }
            }
            RecordEvent.TripMenuDismissed -> overlay.update { it.copy(menu = null) }
            RecordEvent.NameClicked -> onNameClicked()
            is RecordEvent.NameConfirmed -> onNameConfirmed(event.name)
            RecordEvent.NameDialogDismissed -> overlay.update { it.copy(dialog = null) }
            RecordEvent.UnsaveClicked -> onUnsaveClicked()
            RecordEvent.DeleteClicked -> onDeleteClicked()
            is RecordEvent.TripSwiped -> deleteTrip(event.id)
            RecordEvent.UndoClicked -> onUndoClicked()
        }
    }

    /** Cierra la hoja y abre el diálogo con el nombre que ya tenía (o el título de la fila, para editarlo). */
    private fun onNameClicked() {
        val row = state.value.tripMenu?.row ?: return   // la hoja visible (se cierra sola si el viaje ya no está)
        overlay.update { it.copy(menu = null) }
        viewModelScope.launch {
            val trip = getSafely(row.id) ?: return@launch
            val current = trip.savedName?.takeIf { it.isNotBlank() }
            overlay.update { it.copy(dialog = TripNameDialogUi(row.id, initialName = current ?: row.title, renaming = current != null)) }
        }
    }

    /** Pone `savedName` sobre el MISMO viaje (mismo id: `save` lo sustituye), así no se duplica en Guardados. */
    private fun onNameConfirmed(name: String) {
        val dialog = overlay.value.dialog ?: return
        val clean = cleanTripName(name)
        if (clean.isEmpty()) return
        overlay.update { it.copy(dialog = null) }
        viewModelScope.launch {
            val trip = getSafely(dialog.tripId) ?: return@launch
            if (trip.savedName == clean) return@launch
            runSafely { history.save(trip.copy(savedName = clean)) }
        }
    }

    /** Deja de ser «ruta guardada» (sale de Guardados) pero sigue en el historial. */
    private fun onUnsaveClicked() {
        val row = state.value.tripMenu?.row ?: return   // la hoja visible (se cierra sola si el viaje ya no está)
        overlay.update { it.copy(menu = null) }
        viewModelScope.launch {
            val trip = getSafely(row.id) ?: return@launch
            if (trip.savedName == null) return@launch
            runSafely { history.save(trip.copy(savedName = null)) }
        }
    }

    /**
     * Borra ya (la fila desaparece al momento) y guarda la copia completa 5 s para «DESHACER»: vuelve el mismo viaje,
     * con su traza, altimetría y nombre. Un segundo borrado dentro de esos 5 s deja el primero borrado del todo.
     */
    private fun onDeleteClicked() {
        val row = state.value.tripMenu?.row ?: return   // la hoja visible (se cierra sola si el viaje ya no está)
        overlay.update { it.copy(menu = null) }
        deleteTrip(row.id)
    }

    private fun deleteTrip(id: String) {
        viewModelScope.launch {
            val trip = getSafely(id) ?: return@launch
            if (!runSafely { history.delete(trip.id) }) return@launch
            undoJob?.cancel()
            deletedTrip = trip
            overlay.update { it.copy(undo = UndoUi(message = TRIP_DELETED_MESSAGE, actionLabel = UNDO_ACTION_LABEL)) }
            undoJob = launch {
                delay(UNDO_TIMEOUT_MS)
                deletedTrip = null
                overlay.update { it.copy(undo = null) }
            }
        }
    }

    private fun onUndoClicked() {
        undoJob?.cancel()
        undoJob = null
        val trip = deletedTrip
        deletedTrip = null
        overlay.update { it.copy(undo = null) }
        if (trip != null) viewModelScope.launch { runSafely { history.save(trip) } }
    }

    private suspend fun getSafely(id: String): SavedTrip? = try {
        history.get(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Un fallo del disco no tumba la pestaña (§14): no se hace nada y la lista sigue como estaba. */
    private suspend fun runSafely(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    internal companion object {
        const val UNDO_TIMEOUT_MS = 5_000L
        // Literales como en Explorar (los recursos de `core-ui` no se fusionan en los tests de Robolectric).
        val TRIP_DELETED_MESSAGE: String get() = tr(es = "Recorrido borrado", en = "Trip deleted", pt = "Percurso excluído", ptPt = "Percurso apagado")
        val UNDO_ACTION_LABEL: String get() = tr(es = "DESHACER", en = "UNDO", pt = "DESFAZER", ptPt = "ANULAR")
    }
}

/** Nombre de una ruta guardada: sin espacios de sobra y como mucho [MAX_TRIP_NAME_LENGTH] caracteres. */
internal fun cleanTripName(name: String): String = name.trim().split(Regex("\\s+")).joinToString(" ").take(MAX_TRIP_NAME_LENGTH).trim()

internal const val MAX_TRIP_NAME_LENGTH = 40
