package com.nothingmaps.feature.saved.ui

import com.nothingmaps.core.i18n.tr
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.saved.PlaceTime
import com.nothingmaps.core.domain.saved.SaveToListController
import com.nothingmaps.core.domain.saved.SavedTab
import com.nothingmaps.core.domain.saved.TravelTimesUseCase
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.ui.model.MarkerRowUi
import com.nothingmaps.core.ui.model.SavedPlaceCardUi
import com.nothingmaps.core.ui.model.SavedRouteRowUi
import com.nothingmaps.core.ui.model.SavedTabUi
import com.nothingmaps.core.ui.model.SpecialCardUi
import com.nothingmaps.core.ui.model.UndoUi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Lo que necesita cada emisión de [SavedViewModel.state], antes de mezclarlo con los tiempos y `saveTargets`. */
private data class Snapshot(
    val tab: SavedTab,
    val lists: List<SavedList>,
    val special: Map<SpecialPlace, SavedPlace>,
    val markers: List<UserMarker>,
    val trips: List<SavedTrip>,
    val places: List<SavedPlace>,
)

/** Guardados (brief §9.8, plan-guardados.md §2.7, F8a G.8): listas + Casa/Trabajo + Marcadores (D-45) + Rutas
 *  guardadas e historial (D-47), con los tiempos de [TravelTimesUseCase] (pie < 2 km, D-25) para las etiquetas
 *  «N MIN». Casa y Trabajo solo se pintan arriba en la pestaña Favoritos; el resto de pestañas no los llevan. */
@HiltViewModel
class SavedViewModel @Inject constructor(
    private val savedPlaces: SavedPlacesRepository,
    private val userMarkers: UserMarkersRepository,
    private val tripHistory: TripHistoryRepository,
    private val locationProvider: LocationProvider,
    private val travelTimes: TravelTimesUseCase,
    private val placeCache: PlaceCache,
) : ViewModel() {

    private val format = FormatUseCase()
    private val saveToListController = SaveToListController(savedPlaces, viewModelScope)

    private val _state = MutableStateFlow(SavedUiState())
    val state: StateFlow<SavedUiState> = _state.asStateFlow()

    private val effectChannel = Channel<SavedEffect>(Channel.BUFFERED)
    val effects: Flow<SavedEffect> = effectChannel.receiveAsFlow()

    private val selectedTab = MutableStateFlow<SavedTab>(SavedTab.Lista(SavedListIds.FAVORITOS))
    private val origin = MutableStateFlow<LatLng?>(null)

    /** Última foto combinada, para resolver `Place`/`UserMarker` en los eventos sin volver a consultar el repo. */
    private var lastSnapshot: Snapshot? = null
    private var timesJob: Job? = null

    /** Copia del último viaje borrado (G.10, «borrar con deshacer», mismo patrón que `RecordViewModel`): [tripHistory]
     *  ya lo ha borrado; [onUndoClicked] lo restaura con `save` (mismo id → sustituye, no duplica). */
    private var deletedTrip: SavedTrip? = null
    private var undoJob: Job? = null

    init {
        viewModelScope.launch {
            origin.value = runCatching { locationProvider.lastKnown() }.getOrNull()?.position
        }
        viewModelScope.launch { snapshotFlow().collect { (snap, originNow) -> onSnapshot(snap, originNow) } }
        // Aparte del snapshot: la hoja «Guardar en» (PlaceMenu) cambia sin esperar a un recálculo de tiempos.
        viewModelScope.launch { saveToListController.state.collect { targets -> _state.value = _state.value.copy(saveTargets = targets) } }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun snapshotFlow(): Flow<Pair<Snapshot, LatLng?>> {
        val base = combine(selectedTab, savedPlaces.lists(), savedPlaces.special(), userMarkers.markers(), tripHistory.trips()) {
            tab, lists, special, markers, trips ->
            Snapshot(tab, lists, special, markers, trips, emptyList())
        }
        val places = selectedTab.flatMapLatest { tab ->
            if (tab is SavedTab.Lista) savedPlaces.places(tab.id) else flowOf(emptyList())
        }
        val snap = combine(base, places) { s, list -> s.copy(places = list) }
        return combine(snap, origin) { s, o -> s to o }
    }

    /** Cada snapshot nuevo (cambio de pestaña, listas, Casa/Trabajo, marcadores, viajes o ubicación) recalcula los
     *  tiempos: se cancela el cálculo anterior para no mezclar resultados de dos pestañas distintas. */
    private fun onSnapshot(snap: Snapshot, originNow: LatLng?) {
        lastSnapshot = snap
        val isFavoritos = snap.tab.isFavoritos()
        val targets = buildList {
            if (isFavoritos) {
                snap.special[SpecialPlace.CASA]?.let(::add)
                snap.special[SpecialPlace.TRABAJO]?.let(::add)
            }
            addAll(snap.places)
        }

        timesJob?.cancel()
        timesJob = viewModelScope.launch {
            val timesFlow = if (originNow == null || targets.isEmpty()) {
                flowOf(emptyMap<String, PlaceTime>())
            } else {
                travelTimes.times(originNow, targets)
            }
            timesFlow.collect { times -> _state.value = toUiState(snap, times) }
        }
    }

    private fun toUiState(snap: Snapshot, times: Map<String, PlaceTime>): SavedUiState {
        val isFavoritos = snap.tab.isFavoritos()
        val isRutas = snap.tab == SavedTab.Rutas
        val savedRoutesCount = snap.trips.count { it.savedName != null }

        val tabs = snap.lists.map { list -> SavedTabRowUi(SavedTab.Lista(list.id), SavedTabUi(list.name, list.count)) } +
            SavedTabRowUi(SavedTab.Rutas, SavedTabUi(ROUTES_LABEL, savedRoutesCount)) +
            SavedTabRowUi(SavedTab.Marcadores, SavedTabUi(MARKERS_LABEL, snap.markers.size))

        val home = if (isFavoritos) snap.special[SpecialPlace.CASA]?.let { toSpecialCard(it, SpecialPlace.CASA, times) } else null
        val work = if (isFavoritos) snap.special[SpecialPlace.TRABAJO]?.let { toSpecialCard(it, SpecialPlace.TRABAJO, times) } else null

        val places = if (snap.tab is SavedTab.Lista) {
            snap.places.filter { it.special != SpecialPlace.CASA && it.special != SpecialPlace.TRABAJO }
                .map { toPlaceCard(it, times) }
        } else {
            emptyList()
        }

        val markers = if (snap.tab == SavedTab.Marcadores) snap.markers.map(::toMarkerRow) else emptyList()

        val savedRoutes = if (isFavoritos || isRutas) {
            snap.trips.filter { it.savedName != null }.map(::toRouteRow)
        } else {
            emptyList()
        }
        val history = if (isRutas) snap.trips.map(::toRouteRow) else emptyList()

        return SavedUiState(
            tabs = tabs,
            selected = snap.tab,
            home = home,
            work = work,
            places = places,
            markers = markers,
            savedRoutes = savedRoutes,
            history = history,
            saveTargets = saveToListController.state.value,
            dialog = _state.value.dialog,
            undo = _state.value.undo,
            loading = false,
        )
    }

    private fun SavedTab.isFavoritos(): Boolean = this is SavedTab.Lista && id == SavedListIds.FAVORITOS

    private fun toSpecialCard(saved: SavedPlace, kind: SpecialPlace, times: Map<String, PlaceTime>) =
        SpecialCardUi(
            kind = kind,
            placeId = saved.place.id,
            name = saved.place.name,
            address = saved.place.address,
            timeLabel = times[saved.place.id]?.let { format.duration(it.durationS) },
            timeMode = times[saved.place.id]?.mode,
            position = saved.place.position,
        )

    private fun toPlaceCard(saved: SavedPlace, times: Map<String, PlaceTime>) =
        SavedPlaceCardUi(
            placeId = saved.place.id,
            position = saved.place.position,
            name = saved.place.name,
            address = saved.place.address,
            category = saved.place.category,
            timeLabel = times[saved.place.id]?.let { format.duration(it.durationS) },
            isFavorite = SavedListIds.FAVORITOS in saved.listIds,
            timeMode = times[saved.place.id]?.mode,
        )

    private fun toMarkerRow(marker: UserMarker) =
        MarkerRowUi(id = marker.id, icon = marker.icon, name = marker.name ?: MARKER_FALLBACK_NAME, address = marker.address)

    private fun toRouteRow(trip: SavedTrip): SavedRouteRowUi {
        val title = trip.savedName ?: trip.destinationName ?: format.clock(trip.startedAtMs, java.time.ZoneId.systemDefault())
        val elevation = trip.elevation?.let { " · ${format.elevationDelta(it.ascentM)}" } ?: ""
        val stats = "${format.distance(trip.distanceM)} · ${format.duration(trip.movingTimeS)}$elevation"
        return SavedRouteRowUi(tripId = trip.id, mode = trip.mode, title = title, statsLabel = stats)
    }

    fun onEvent(event: SavedEvent) {
        when (event) {
            is SavedEvent.TabSelected -> selectedTab.value = event.tab
            SavedEvent.MenuClicked -> Unit // la pantalla abre el menú local (Nueva lista / Casa / Trabajo)
            SavedEvent.NewListClicked -> setDialog(SavedDialogUi.NuevaLista)
            is SavedEvent.NewListConfirmed -> {
                viewModelScope.launch { savedPlaces.createList(event.name) }
                setDialog(null)
            }
            is SavedEvent.RenameListClicked -> setDialog(SavedDialogUi.Renombrar(event.id, event.name))
            is SavedEvent.RenameList -> {
                viewModelScope.launch { savedPlaces.renameList(event.id, event.name) }
                setDialog(null)
            }
            is SavedEvent.DeleteListClicked -> setDialog(SavedDialogUi.ConfirmarBorrado(event.id, event.name))
            is SavedEvent.DeleteList -> {
                if (event.id != SavedListIds.FAVORITOS && event.id != SavedListIds.QUIERO_IR) {
                    viewModelScope.launch { savedPlaces.deleteList(event.id) }
                    if (selectedTab.value == SavedTab.Lista(event.id)) selectedTab.value = SavedTab.Lista(SavedListIds.FAVORITOS)
                }
                setDialog(null)
            }
            SavedEvent.DialogDismissed -> setDialog(null)

            is SavedEvent.PlaceClicked -> emit(SavedEffect.FocusPlace(event.placeId))
            is SavedEvent.DirectionsClicked -> directions(event.placeId)
            is SavedEvent.PlaceMenu -> findPlace(event.placeId)?.let { saveToListController.open(it) }
            is SavedEvent.RemoveFromList -> removeFromList(event.placeId)
            is SavedEvent.PlaceRenameClicked -> findPlace(event.placeId)?.let { setDialog(SavedDialogUi.RenombrarLugar(it.id, it.name)) }
            is SavedEvent.RenamePlace -> renamePlace(event.placeId, event.name)

            is SavedEvent.SpecialClicked -> specialClicked(event.kind)
            is SavedEvent.SpecialPicked -> {
                val place = placeCache.get(event.placeId)
                if (place != null) viewModelScope.launch { savedPlaces.setSpecial(event.kind, place) }
            }

            is SavedEvent.MarkerClicked -> emit(SavedEffect.FocusMarker(event.id))
            is SavedEvent.MarkerDirections -> markerDirections(event.id)
            is SavedEvent.MarkerRenameClicked -> lastSnapshot?.markers?.firstOrNull { it.id == event.id }?.let {
                setDialog(SavedDialogUi.RenombrarMarcador(it.id, it.name.orEmpty()))
            }
            is SavedEvent.RenameMarker -> renameMarker(event.id, event.name)

            is SavedEvent.RouteClicked -> emit(SavedEffect.OpenTrip(event.tripId))
            is SavedEvent.RouteDeleted -> deleteRoute(event.tripId)
            is SavedEvent.RouteRenameClicked -> viewModelScope.launch {
                val trip = tripHistory.get(event.tripId) ?: return@launch
                setDialog(SavedDialogUi.RenombrarRuta(event.tripId, trip.savedName?.takeIf { it.isNotBlank() } ?: event.title))
            }
            is SavedEvent.RenameRoute -> renameRoute(event.tripId, event.name)
            SavedEvent.UndoClicked -> onUndoClicked()

            SavedEvent.ExploreTabClicked -> emit(SavedEffect.OpenExplore)
            SavedEvent.RoutesTabClicked -> emit(SavedEffect.OpenRoutes)
            SavedEvent.SettingsTabClicked -> emit(SavedEffect.OpenSettings)

            is SavedEvent.ListToggled -> saveToListController.toggleList(event.id)
            is SavedEvent.SpecialToggled -> saveToListController.toggleSpecial(event.kind)
            is SavedEvent.SaveTargetsNewList -> saveToListController.newList(event.name)
            SavedEvent.SaveTargetsConfirmed -> saveToListController.confirm()
            SavedEvent.SaveTargetsDismissed -> saveToListController.dismiss()
        }
    }

    private fun setDialog(dialog: SavedDialogUi?) {
        _state.value = _state.value.copy(dialog = dialog)
    }

    private fun directions(placeId: String) {
        val saved = findSavedPlace(placeId) ?: return
        val mode = saved.preferredMode ?: TravelMode.COCHE
        val place = saved.place
        emit(SavedEffect.OpenPlanner(PlannerDest(place.id, place.name, place.position.lat, place.position.lon, mode)))
    }

    /** Borra ya (la fila desaparece al momento con el flujo de [tripHistory]) y guarda la copia completa 5 s para
     *  «DESHACER» (mismo patrón que `RecordViewModel.onDeleteClicked`, G.6). */
    private fun deleteRoute(tripId: String) {
        viewModelScope.launch {
            val trip = tripHistory.get(tripId) ?: return@launch
            tripHistory.delete(tripId)
            undoJob?.cancel()
            deletedTrip = trip
            _state.value = _state.value.copy(undo = UndoUi(ROUTE_DELETED_MESSAGE, UNDO_ACTION_LABEL))
            undoJob = launch {
                delay(UNDO_TIMEOUT_MS)
                deletedTrip = null
                _state.value = _state.value.copy(undo = null)
            }
        }
    }

    /** Pone `savedName` sobre el MISMO viaje (mismo id: `save` lo sustituye), así pasa a «RUTAS GUARDADAS» sin
     *  duplicarse; mismas reglas que `RecordViewModel.onNameConfirmed` (G.6). */
    private fun renameRoute(tripId: String, name: String) {
        val clean = cleanName(name)
        setDialog(null)
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val trip = tripHistory.get(tripId) ?: return@launch
            if (trip.savedName != clean) tripHistory.save(trip.copy(savedName = clean))
        }
    }

    private fun renamePlace(placeId: String, name: String) {
        val clean = cleanName(name)
        setDialog(null)
        if (clean.isEmpty() || findPlace(placeId)?.name == clean) return
        viewModelScope.launch { savedPlaces.renamePlace(placeId, clean) }
    }

    /** Conserva el icono: [UserMarkersRepository.update] cambia los dos a la vez. */
    private fun renameMarker(id: String, name: String) {
        val clean = cleanName(name)
        setDialog(null)
        if (clean.isEmpty()) return
        val marker = lastSnapshot?.markers?.firstOrNull { it.id == id } ?: return
        if (marker.name != clean) viewModelScope.launch { userMarkers.update(id, marker.icon, clean) }
    }

    private fun cleanName(name: String) = name.trim().replace(Regex("\\s+"), " ").take(MAX_ROUTE_NAME_LENGTH)

    private fun onUndoClicked() {
        undoJob?.cancel()
        undoJob = null
        val trip = deletedTrip
        deletedTrip = null
        _state.value = _state.value.copy(undo = null)
        if (trip != null) viewModelScope.launch { tripHistory.save(trip) }
    }

    private fun markerDirections(id: String) {
        val marker = lastSnapshot?.markers?.firstOrNull { it.id == id } ?: return
        emit(SavedEffect.OpenPlanner(PlannerDest(marker.placeId, marker.name ?: MARKER_FALLBACK_NAME, marker.position.lat, marker.position.lon)))
    }

    private fun specialClicked(kind: SpecialPlace) {
        val saved = lastSnapshot?.special?.get(kind)
        if (saved != null) {
            emit(SavedEffect.FocusPlace(saved.place.id))
        } else {
            val purpose = if (kind == SpecialPlace.CASA) SearchPurpose.ELEGIR_CASA else SearchPurpose.ELEGIR_TRABAJO
            emit(SavedEffect.PickSpecial(purpose))
        }
    }

    private fun removeFromList(placeId: String) {
        val tab = selectedTab.value
        if (tab !is SavedTab.Lista) return
        val saved = findSavedPlace(placeId) ?: return
        viewModelScope.launch { savedPlaces.setMembership(saved.place, saved.listIds - tab.id) }
    }

    private fun findSavedPlace(placeId: String): SavedPlace? {
        val snap = lastSnapshot ?: return null
        return snap.places.firstOrNull { it.place.id == placeId }
            ?: snap.special.values.firstOrNull { it.place.id == placeId }
    }

    private fun findPlace(placeId: String): Place? = findSavedPlace(placeId)?.place

    private fun emit(effect: SavedEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }

    private companion object {
        // Propiedades `get()` (no `const`): el texto sigue al idioma de la interfaz en cada uso.
        val ROUTES_LABEL: String get() = tr("Rutas", "Routes", "Rotas")
        val MARKERS_LABEL: String get() = tr("Marcadores", "Markers", "Marcadores")
        val MARKER_FALLBACK_NAME: String get() = tr("Marcador", "Marker", "Marcador")
        const val UNDO_TIMEOUT_MS = 5_000L
        const val MAX_ROUTE_NAME_LENGTH = 40   // = MAX_TRIP_NAME_LENGTH de la pestaña Rutas
        val ROUTE_DELETED_MESSAGE: String get() = tr("Ruta borrada", "Route deleted", "Rota excluída", ptPt = "Rota eliminada")
        val UNDO_ACTION_LABEL: String get() = tr("DESHACER", "UNDO", "DESFAZER", ptPt = "ANULAR")
    }
}
