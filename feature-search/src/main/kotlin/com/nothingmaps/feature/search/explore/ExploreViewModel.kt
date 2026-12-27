package com.nothingmaps.feature.search.explore

import com.nothingmaps.core.model.SpeedCameraRepository
import kotlin.math.pow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.place.OsmPoi
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.PlaceIds
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.map.MapPoi
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.map.location.LocationAvailability
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.ui.model.UndoUi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * VM de Explorar (brief §9.1, T4.1 recortado a hoy; G.7 plan-guardados.md §2.7). La ubicación en vivo se expone en
 * [location] (posición + rumbo de brújula) con `WhileSubscribed`: la pantalla la recolecta con
 * `collectAsStateWithLifecycle`, así que se cancela sola al salir (mismo patrón que pide el encargo del planificador).
 *
 * POI, resultado de Buscar (`PlacePicked`) y guardado tocado (`SavedPinClicked`) abren la ficha de lugar (D-46,
 * `ExploreSelection.Lugar`) cuando [AppPreferences.openPlaceSheet] está activado; si no, van directos al
 * planificador, como antes de F8a. El `Place` viaja por [InMemoryPlaceCache] (lo deja
 * [com.nothingmaps.feature.search.search.SearchViewModel] al volver de Buscar, o este VM al tocar un POI/guardado).
 */
@HiltViewModel
class ExploreViewModel @Inject constructor(
    private val locationProvider: LocationProvider,
    private val availability: LocationAvailability,
    private val userMarkers: UserMarkersRepository,
    private val resolvePlaceName: ResolvePlaceNameUseCase,
    private val placeCache: InMemoryPlaceCache,
    private val preferences: AppPreferences,
    private val savedPlaces: SavedPlacesRepository,
    private val speedCameras: SpeedCameraRepository,
) : ViewModel() {

    private val format = FormatUseCase()

    private val _state = MutableStateFlow(ExploreUiState())
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    private val effectChannel = Channel<ExploreEffect>(Channel.BUFFERED)
    val effects: Flow<ExploreEffect> = effectChannel.receiveAsFlow()

    /** Última posición conocida (Fused `lastLocation`): primer encuadre sin esperar al primer fix. */
    private val lastKnown = MutableStateFlow<LocationFix?>(null)

    /** Marcadores propios cargados (por id), para reconstruir el editor al pulsar «Editar» y el `Place` de
     *  «Cómo llegar» sin volver a leer el repositorio. */
    private var markersById: Map<String, UserMarker> = emptyMap()

    /** Marcador recién borrado, vivo mientras dura la píldora «Deshacer» (plan §4: 5 s, sin diálogo). */
    private var pendingUndo: UserMarker? = null
    private var undoJob: Job? = null

    /**
     * Fix + rumbo de brújula en vivo, para el puck del mapa (brief §7.3). Con la ubicación usable y aún sin fix, el
     * puck sale ya en la última posición conocida (la entrada animada del mapa arranca con ella).
     */
    val location: StateFlow<Pair<LocationFix, Float?>?> = combine(
        locationProvider.fixes().map<LocationFix, LocationFix?> { it }.onStart { emit(null) },
        lastKnown,
        availability.status,
        locationProvider.compassHeading().map<Float, Float?> { it }.onStart { emit(null) },
    ) { fix, last, status, heading ->
        val shown = fix ?: last.takeIf { status.usable }
        shown?.let { it to heading }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            availability.status.collect { status ->
                // La píldora NO espera a PermissionResult: con el permiso ya concedido y la ubicación del sistema
                // apagada se enseña desde el primer estado (antes dependía de `permissionAsked` y, si ese evento no
                // llegaba, Explorar se quedaba sin aviso).
                _state.value = _state.value.withStatus(status)
                if (status.permissionGranted && lastKnown.value == null) {
                    lastKnown.value = runCatching { locationProvider.lastKnown() }.getOrNull()
                }
                val last = lastKnown.value
                val current = _state.value
                // Sin ubicación usable no hay puck, pero el mapa no se queda en el mundo: arranca en la última
                // conocida o, sin ella, en España a zoom 5 (y pasa a la última conocida si aparece después).
                if (last != null && (current.initialCamera == null || current.initialCamera == FALLBACK_CAMERA)) {
                    _state.value = current.copy(initialCamera = last.position, initialZoom = EXPLORE_ZOOM)
                } else if (current.initialCamera == null) {
                    _state.value = current.copy(initialCamera = FALLBACK_CAMERA, initialZoom = FALLBACK_ZOOM)
                }
            }
        }
        // Marcadores propios (D-45): siempre visibles, no solo con la hoja abierta (si el repositorio Room aún no
        // está cableado, `EmptyUserMarkersRepository` emite una lista vacía y esto no falla).
        viewModelScope.launch {
            userMarkers.markers().collect { list ->
                markersById = list.associateBy { it.id }
                val selectedId = selectedMarkerId()
                _state.value = _state.value.copy(userMarkers = list.map { it.toPin(selectedId) })
            }
        }
        // Guardados (petición del cliente: «los marcadores y guardados deberían aparecer en el mapa»), siempre
        // visibles como los marcadores propios (§6 capa 22, G.4).
        if (savedPlaces.isAvailable) {
            viewModelScope.launch {
                savedPlaces.allSaved().collect { list ->
                    _state.value = _state.value.copy(
                        savedPins = list.map { sp ->
                            val kind = when (sp.special) {
                                SpecialPlace.CASA -> SavedPinKind.CASA
                                SpecialPlace.TRABAJO -> SavedPinKind.TRABAJO
                                null -> SavedPinKind.FAVORITO
                            }
                            SavedPin(sp.place.id, sp.place.position, sp.place.name, kind)
                        },
                    )
                }
            }
        }
    }

    private var radarJob: Job? = null

    /**
     * Radares de Explorar (F10): solo con «Radares en el mapa» activado y desde z11; el rectángulo cubre de sobra la
     * pantalla (≈ 2,5 × la anchura de un mosaico a ese zoom) para no recargar a cada pequeño movimiento.
     */
    private fun onViewport(center: LatLng, zoom: Double) {
        radarJob?.cancel()
        radarJob = viewModelScope.launch {
            val enabled = runCatching { preferences.showRadars.first() }.getOrDefault(false)
            if (!enabled || zoom < RADAR_MIN_ZOOM) {
                if (_state.value.radars.isNotEmpty()) _state.value = _state.value.copy(radars = emptyList())
                return@launch
            }
            val span = 360.0 / 2.0.pow(zoom) * 2.5
            val list = runCatching {
                speedCameras.inBounds(center.lat - span, center.lon - span, center.lat + span, center.lon + span)
            }.getOrDefault(emptyList())
            val pins = list.flatMap { listOfNotNull(it.position, it.end) }.map { com.nothingmaps.core.map.RadarPin(it) }
            if (pins != _state.value.radars) _state.value = _state.value.copy(radars = pins)
        }
    }

    fun onEvent(event: ExploreEvent) {
        when (event) {
            ExploreEvent.SearchClicked -> emit(ExploreEffect.OpenSearch)
            ExploreEvent.VoiceClicked -> emit(ExploreEffect.OpenVoiceSearch)
            is ExploreEvent.ViewportChanged -> onViewport(event.center, event.zoom)
            ExploreEvent.LocateClicked -> Unit // la recentra la propia pantalla (cámara, no negocio)
            ExploreEvent.RoutesFabClicked -> emit(ExploreEffect.OpenPlanner(PlannerDest()))
            ExploreEvent.RecordTabClicked -> emit(ExploreEffect.OpenRecord)
            ExploreEvent.SavedTabClicked -> emit(ExploreEffect.OpenSaved)
            ExploreEvent.SettingsClicked -> emit(ExploreEffect.OpenSettings)
            is ExploreEvent.PoiClicked -> onPoiClicked(event.poi)
            is ExploreEvent.LongPressed -> onLongPressed(event.point)
            is ExploreEvent.PermissionResult -> {
                _state.value = _state.value.copy(permissionAsked = true)
                // Relee permiso y ubicación del sistema: si se acaba de conceder, fixes() se reengancha solo.
                availability.refresh()
                _state.value = _state.value.withStatus(availability.status.value)
            }
            is ExploreEvent.UserMarkerClicked -> selectMarker(event.id)
            ExploreEvent.PutMarkerClicked -> onPutMarkerClicked()
            is ExploreEvent.MarkerIconPicked -> updateEditor { it.copy(icon = event.icon) }
            is ExploreEvent.MarkerNameChanged -> updateEditor { it.copy(name = event.name.take(MAX_NAME_LENGTH)) }
            ExploreEvent.MarkerSaveClicked -> onMarkerSaveClicked()
            ExploreEvent.MarkerEditClicked -> onMarkerEditClicked()
            ExploreEvent.MarkerDeleteClicked -> onMarkerDeleteClicked()
            ExploreEvent.UndoClicked -> onUndoClicked()
            ExploreEvent.DirectionsClicked -> onDirectionsClicked()
            ExploreEvent.SelectionDismissed -> _state.value = _state.value.copy(selection = null)
            is ExploreEvent.PlacePicked -> onPlacePicked(event.placeId)
            is ExploreEvent.SavedPinClicked -> onSavedPinClicked(event.placeId)
            is ExploreEvent.PlaceSheetDirections -> {
                _state.value = _state.value.copy(selection = null)
                emit(ExploreEffect.OpenPlanner(event.dest))
            }
        }
    }

    private fun ExploreUiState.withStatus(status: LocationAvailability.Status): ExploreUiState = copy(
        hasPermission = status.permissionGranted,
        locationOff = !status.systemLocationEnabled || (permissionAsked && !status.permissionGranted),
        systemLocationOff = !status.systemLocationEnabled,
    )

    /** POI tocado en el mapa (D-46): id sintético `geo:` (D-44, no viene de Photon) para que la ficha y el
     *  `PlaceCache` lo compartan; criterio de aceptación de G.7: «POI → `Lugar` con `Place` en `PlaceCache`». */
    private fun onPoiClicked(poi: MapPoi) {
        val place = Place(
            id = PlaceIds.geo(poi.position),
            name = poi.name,
            position = poi.position,
            kind = PlaceKind.POI,
            category = poi.category,
            categoryLabel = poi.category?.let { OsmPoi.defaultLabel(it) },
        )
        placeCache.put(place)
        openPlaceOrPlanner(place)
    }

    /** Resultado de Buscar (D-46): `SearchViewModel` ya decidió con `openPlaceSheet` si vuelve por aquí o va
     *  directa al planificador (`RESULT_PICKED_PLACE_ID` solo llega con el ajuste activado); se relee igual, por
     *  si algún día otra ruta manda este evento sin pasar por Buscar. El `Place` puede no estar en caché si Buscar
     *  se saltó ese paso; sin él, el planificador se queda con solo el id (D-19: peor caso ya contemplado). */
    private fun onPlacePicked(placeId: String) {
        val place = placeCache.get(placeId)
        if (place != null) {
            openPlaceOrPlanner(place)
        } else {
            emit(ExploreEffect.OpenPlanner(PlannerDest(destPlaceId = placeId)))
        }
    }

    /** Guardado tocado en el mapa (§6 capa 22): mismo criterio que [onPoiClicked]/[onPlacePicked]. */
    private fun onSavedPinClicked(placeId: String) {
        viewModelScope.launch {
            val saved = runCatching { savedPlaces.get(placeId) }.getOrNull() ?: return@launch
            placeCache.put(saved.place)
            openPlaceOrPlanner(saved.place)
        }
    }

    /** D-46: con `openPlaceSheet` activado abre la ficha (slot `placeSheet`); si no, directo al planificador. */
    private fun openPlaceOrPlanner(place: Place) {
        viewModelScope.launch {
            val openSheet = runCatching { preferences.openPlaceSheet.first() }.getOrDefault(true)
            if (openSheet) {
                _state.value = _state.value.copy(selection = ExploreSelection.Lugar(place.id, place.position))
            } else {
                emit(
                    ExploreEffect.OpenPlanner(
                        PlannerDest(destPlaceId = place.id, destName = place.name, destLat = place.position.lat, destLon = place.position.lon),
                    ),
                )
            }
        }
    }

    // ---- G.7: pulsación larga y marcadores propios (plan §4) --------------------------------------------------

    private fun onLongPressed(point: LatLng) {
        _state.value = _state.value.copy(
            selection = ExploreSelection.PuntoMarcado(
                point = point,
                address = null,
                loadingAddress = true,
                distanceLabel = distanceLabel(point),
            ),
        )
        viewModelScope.launch {
            val name = resolvePlaceName(point)
            _state.update { current ->
                val sel = current.selection
                if (sel is ExploreSelection.PuntoMarcado && sel.point == point) {
                    current.copy(selection = sel.copy(address = name, loadingAddress = false))
                } else {
                    current
                }
            }
        }
    }

    private fun onPutMarkerClicked() {
        val sel = _state.value.selection as? ExploreSelection.PuntoMarcado ?: return
        _state.value = _state.value.copy(
            selection = ExploreSelection.EditorMarcador(
                markerId = null,
                point = sel.point,
                icon = MarkerIcon.PUNTO,
                name = "",
                address = sel.address,
                saving = false,
            ),
        )
    }

    private fun selectMarker(id: String) {
        val marker = markersById[id] ?: return
        _state.value = _state.value.copy(selection = marker.toSelection())
        refreshSelectedPin()
    }

    private fun onMarkerEditClicked() {
        val sel = _state.value.selection as? ExploreSelection.Marcador ?: return
        val marker = markersById[sel.markerId] ?: return
        _state.value = _state.value.copy(
            selection = ExploreSelection.EditorMarcador(
                markerId = marker.id,
                point = marker.position,
                icon = marker.icon,
                name = marker.name.orEmpty(),
                address = marker.address,
                saving = false,
            ),
        )
    }

    private fun onMarkerSaveClicked() {
        val sel = _state.value.selection as? ExploreSelection.EditorMarcador ?: return
        _state.value = _state.value.copy(selection = sel.copy(saving = true))
        viewModelScope.launch {
            val name = sel.name.trim().take(MAX_NAME_LENGTH).ifBlank { null }
            val marker = if (sel.markerId == null) {
                userMarkers.add(sel.point, sel.icon, name, sel.address)
            } else {
                userMarkers.update(sel.markerId, sel.icon, name)
                markersById[sel.markerId]?.copy(icon = sel.icon, name = name) ?: return@launch
            }
            _state.value = _state.value.copy(selection = marker.toSelection())
            refreshSelectedPin()
        }
    }

    private fun onMarkerDeleteClicked() {
        val sel = _state.value.selection as? ExploreSelection.Marcador ?: return
        viewModelScope.launch {
            val deleted = userMarkers.delete(sel.markerId) ?: return@launch
            pendingUndo = deleted
            undoJob?.cancel()
            _state.value = _state.value.copy(
                selection = null,
                // Literales (no `context.getString`, ver strings_guardados.xml `saved_marker_deleted`/`saved_undo`):
                // el mismo patrón con recursos de `core-ui` revienta en los tests de Robolectric de este módulo
                // (`Resources$NotFoundException`, recurso sin fusionar en el paquete de test de `:feature-search`).
                undo = UndoUi(message = MARKER_DELETED_MESSAGE, actionLabel = UNDO_ACTION_LABEL),
            )
            undoJob = launch {
                delay(UNDO_TIMEOUT_MS)
                _state.value = _state.value.copy(undo = null)
                pendingUndo = null
            }
        }
    }

    private fun onUndoClicked() {
        undoJob?.cancel()
        val marker = pendingUndo ?: return
        pendingUndo = null
        _state.value = _state.value.copy(undo = null)
        viewModelScope.launch { userMarkers.restore(marker) }
    }

    private fun onDirectionsClicked() {
        val sel = _state.value.selection
        val dest = when (sel) {
            is ExploreSelection.PuntoMarcado -> PlannerDest(destLat = sel.point.lat, destLon = sel.point.lon, destName = sel.address)
            is ExploreSelection.Marcador -> markersById[sel.markerId]?.let { marker ->
                PlannerDest(
                    destPlaceId = marker.placeId,
                    destName = marker.name ?: marker.address,
                    destLat = marker.position.lat,
                    destLon = marker.position.lon,
                )
            }
            else -> null
        } ?: return
        _state.value = _state.value.copy(selection = null)
        emit(ExploreEffect.OpenPlanner(dest))
    }

    private fun updateEditor(transform: (ExploreSelection.EditorMarcador) -> ExploreSelection.EditorMarcador) {
        val sel = _state.value.selection as? ExploreSelection.EditorMarcador ?: return
        _state.value = _state.value.copy(selection = transform(sel))
    }

    private fun selectedMarkerId(): String? = when (val sel = _state.value.selection) {
        is ExploreSelection.Marcador -> sel.markerId
        is ExploreSelection.EditorMarcador -> sel.markerId
        else -> null
    }

    private fun refreshSelectedPin() {
        val selectedId = selectedMarkerId()
        _state.value = _state.value.copy(userMarkers = markersById.values.map { it.toPin(selectedId) })
    }

    private fun UserMarker.toSelection(): ExploreSelection.Marcador = ExploreSelection.Marcador(
        markerId = id,
        icon = icon,
        name = name ?: MARKER_DEFAULT_NAME,
        address = address,
    )

    private fun UserMarker.toPin(selectedId: String?): UserMarkerPin = UserMarkerPin(
        id = id,
        position = position,
        iconKey = icon.key,
        label = name,
        selected = id == selectedId,
    )

    /** Distancia desde la última posición conocida, ya formateada (§4: «a la derecha del título si hay fix»). */
    private fun distanceLabel(point: LatLng): String? {
        val from = lastKnown.value?.position ?: return null
        return format.distance(haversineM(from, point))
    }

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h.coerceAtMost(1.0)))
    }

    private fun emit(effect: ExploreEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }

    private companion object {
        const val MAX_NAME_LENGTH = 40
        const val UNDO_TIMEOUT_MS = 5_000L
        const val EARTH_RADIUS_M = 6_371_000.0
        // Mismo texto que `core-ui` strings_guardados.xml (`saved_marker_default_name`/`saved_marker_deleted`/
        // `saved_undo`, en mayúsculas); en literal por el `Resources$NotFoundException` de más arriba.
        val MARKER_DEFAULT_NAME: String get() = tr(es = "Marcador", en = "Marker", pt = "Marcador")
        val MARKER_DELETED_MESSAGE: String get() = tr(es = "Marcador borrado", en = "Marker deleted", pt = "Marcador excluído", ptPt = "Marcador eliminado")
        val UNDO_ACTION_LABEL: String get() = tr(es = "DESHACER", en = "UNDO", pt = "DESFAZER", ptPt = "ANULAR")
    }
}

private const val RADAR_MIN_ZOOM = 11.0
