package com.nothingmaps.feature.routes.planner

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.RouteTagsUseCase
import com.nothingmaps.core.domain.routes.CalculateRoutesUseCase
import com.nothingmaps.core.domain.routes.EnrichRouteUseCase
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.routes.InMemoryRouteSelectionStore
import com.nothingmaps.core.domain.routes.ModeRoutes
import com.nothingmaps.core.domain.routes.ModeStatus
import com.nothingmaps.core.map.MapPoi
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.domain.saved.CoordsFormat
import com.nothingmaps.core.domain.saved.PlaceIds
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.domain.saved.SaveToListController
import com.nothingmaps.core.domain.saved.SaveToast
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.model.toPlace
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteSelection
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.TransitItinerary
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.ui.model.AlternativeUi
import com.nothingmaps.core.ui.model.ElevationUi
import com.nothingmaps.core.ui.model.ModeTabUi
import com.nothingmaps.core.ui.model.PlannerHeaderUi
import com.nothingmaps.core.ui.model.RouteTagUi
import com.nothingmaps.core.ui.model.StepUi
import com.nothingmaps.core.ui.model.TransitSheetUi
import com.nothingmaps.core.ui.model.TransitStatus
import com.nothingmaps.feature.routes.R
import com.nothingmaps.feature.routes.planner.transit.TransitUiMapper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Planificador (brief §9.4, T5.1 recortado a hoy). */
@HiltViewModel
class PlannerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    val locationProvider: com.nothingmaps.core.model.LocationProvider,
    private val calculateRoutes: CalculateRoutesUseCase,
    private val enrichRoute: EnrichRouteUseCase,
    private val placeCache: InMemoryPlaceCache,
    private val routeSelectionStore: InMemoryRouteSelectionStore,
    private val navigationSessionController: NavigationSessionController,
    private val savedPlaces: SavedPlacesRepository,
    private val userMarkers: UserMarkersRepository,
    private val resolvePlaceName: ResolvePlaceNameUseCase,
    private val transitRepository: TransitRepository,
) : ViewModel() {

    private val format = FormatUseCase()
    private val routeTags = RouteTagsUseCase()
    private val dest: PlannerDest = savedStateHandle.toRoute()

    private val _state = MutableStateFlow(PlannerUiState(mode = dest.mode))
    val state: StateFlow<PlannerUiState> = _state.asStateFlow()

    private val effectChannel = Channel<PlannerEffect>(Channel.BUFFERED)
    val effects: Flow<PlannerEffect> = effectChannel.receiveAsFlow()

    // Se guarda para qué campo se abrió el buscador (OriginClicked/DestinationClicked): PlacePicked
    // lo usa en vez de adivinarlo a partir del estado (bug: con destino ya elegido, `asOrigin` salía mal).
    private var pickForOrigin: Boolean = false

    private var origin: Waypoint? = null
    /** Cada cambio de destino recalcula si está guardado (estrella, G.9). */
    private var destination: Waypoint? = resolveInitialDestination()
        set(value) {
            field = value
            refreshSaved()
        }
    private var cached: Map<TravelMode, ModeRoutes> = emptyMap()
    private var autoStarted = false
    private var calcJob: Job? = null
    private var enrichJob: Job? = null

    // ---- G.9: estrella, hoja «Guardar en», marcadores y guardados en el mapa ----
    private val saveController = SaveToListController(savedPlaces, viewModelScope)
    private var savedJob: Job? = null
    private var toastJob: Job? = null
    private var nameJob: Job? = null

    // ---- Transporte público: se pide SOLO al tocar la pestaña (y «Más tarde» / «Reintentar» / cambio de puntos con
    // la pestaña abierta). Nada en segundo plano ni con las otras pestañas. ----
    private val transitMapper = TransitUiMapper(format)
    private var transitSelected = false
    /** Origen y destino de los resultados que hay (o se están pidiendo); null = nada pedido. */
    private var transitFor: Pair<LatLng, LatLng>? = null
    private var transitStatus = TransitStatus.IDLE
    private var transitOptions: List<TransitItinerary> = emptyList()
    private var transitCursor: String? = null
    private var transitLoadingLater = false
    private var transitLaterFailed = false
    private var transitDetailId: String? = null
    private var transitJob: Job? = null

    init {
        // El destino inicial se enseña ya: antes solo llegaba al estado con `rebuild()` (tras calcular), así que sin
        // ubicación (sin origen no se calcula) el planificador abría en «Elige destino» viniendo de Guardados.
        _state.value = _state.value.copy(destination = destination)
        viewModelScope.launch { fetchOrigin() }
        initialDestinationName()
        refreshSaved()
        viewModelScope.launch { saveController.state.collect { t -> _state.value = _state.value.copy(saveTargets = t) } }
        viewModelScope.launch { saveController.toast.collect { showToast(it) } }
        if (savedPlaces.isAvailable) {
            viewModelScope.launch { savedPlaces.savedIds().collect { refreshSaved() } }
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
        if (userMarkers.isAvailable) {
            viewModelScope.launch {
                userMarkers.markers().collect { list ->
                    _state.value = _state.value.copy(
                        userMarkers = list.map { m -> UserMarkerPin(m.id, m.position, m.icon.key, m.name) },
                    )
                }
            }
        }
    }

    /**
     * Nombre legible del destino inicial (G.16): un marcador propio (`mk:<id>`) usa su nombre, su dirección o, si
     * no tiene ninguno, [ResolvePlaceNameUseCase]; un destino que llega sin nombre también se resuelve.
     */
    private fun initialDestinationName() {
        val markerId = dest.destPlaceId?.let { PlaceIds.markerId(it) }
        if (markerId != null) {
            nameJob = viewModelScope.launch {
                val marker = safely { userMarkers.get(markerId) } ?: return@launch
                val placeId = marker.placeId
                val current = destination
                if (current != null && current.placeId != placeId) return@launch   // ya se cambió el destino
                if (current == null) {
                    // Sin coordenadas ni caché: el marcador da el punto.
                    destination = Waypoint(marker.position, markerDisplayName(marker), placeId = placeId)
                    rebuild()
                    maybeCalculate()
                }
                val start = destination ?: return@launch
                val name = marker.name ?: marker.address ?: safely { resolvePlaceName(marker.position) } ?: return@launch
                renameDestinationIfStill(placeId, start.position, name)
            }
        } else if (dest.destName.isNullOrBlank() && dest.destLat != null && dest.destLon != null) {
            destination?.let { d -> resolveDestinationName(d.position) }
        }
    }

    private fun markerDisplayName(marker: UserMarker): String =
        marker.name ?: marker.address ?: CoordsFormat.format(marker.position)

    /** Pone el nombre resuelto solo si el destino sigue siendo el mismo punto (el usuario pudo cambiarlo). */
    private fun renameDestinationIfStill(placeId: String?, position: LatLng, name: String) {
        val d = destination ?: return
        if (d.position != position || d.placeId != placeId || d.name == name) return
        destination = d.copy(name = name)
        rebuild()
    }

    /** Destino sin nombre (arrastrado, POI sin nombre, venido sin nombre): coordenadas al momento y G.16 después. */
    private fun resolveDestinationName(position: LatLng) {
        nameJob?.cancel()
        nameJob = viewModelScope.launch {
            val name = safely { resolvePlaceName(position) } ?: return@launch
            renameDestinationIfStill(destination?.placeId, position, name)
        }
    }

    private suspend fun <T> safely(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** El destino como [Place] para guardarlo; null si no hay destino o si es «Tu ubicación» (tras invertir). */
    private fun destinationPlace(): Place? {
        val d = destination ?: return null
        if (d.isCurrentLocation) return null
        val id = d.placeId
        id?.let { placeCache.get(it) }?.let { cached -> return cached.copy(name = d.name) }
        return Place(
            id = id ?: PlaceIds.geo(d.position),
            name = d.name,
            position = d.position,
            kind = if (id == null || PlaceIds.isMarker(id)) PlaceKind.PUNTO_MARCADO else PlaceKind.POI,
        )
    }

    private fun refreshSaved() {
        savedJob?.cancel()
        val place = destinationPlace()
        if (place == null || !savedPlaces.isAvailable) {
            _state.value = _state.value.copy(destinationSaved = null)
            return
        }
        savedJob = viewModelScope.launch {
            val saved = safely { savedPlaces.match(place) } != null
            _state.value = _state.value.copy(destinationSaved = saved)
        }
    }

    private fun showToast(toast: SaveToast) {
        val ui = when (toast) {
            is SaveToast.GuardadoEn -> PlannerToastUi(
                UndoUi(
                    message = context.getString(R.string.planner_saved_in, toast.listName),
                    actionLabel = context.getString(com.nothingmaps.core.ui.R.string.saved_change).uppercase(),
                ),
                PlannerToastAction.CAMBIAR,
            )
            SaveToast.Quitado -> PlannerToastUi(
                UndoUi(
                    message = context.getString(R.string.planner_removed_from_favorites),
                    actionLabel = context.getString(com.nothingmaps.core.ui.R.string.saved_undo).uppercase(),
                ),
                PlannerToastAction.DESHACER,
            )
        }
        _state.value = _state.value.copy(toast = ui)
        refreshSaved()
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(TOAST_MS)
            _state.value = _state.value.copy(toast = null)
        }
    }

    private fun dismissToast() {
        toastJob?.cancel()
        _state.value = _state.value.copy(toast = null)
    }

    private fun resolveInitialDestination(): Waypoint? {
        val lat = dest.destLat
        val lon = dest.destLon
        return if (lat != null && lon != null) {
            // Sin nombre: coordenadas al momento; initialDestinationName() pone el nombre legible (G.16).
            Waypoint(LatLng(lat, lon), dest.destName?.takeIf { it.isNotBlank() } ?: CoordsFormat.format(LatLng(lat, lon)), placeId = dest.destPlaceId)
        } else {
            // Sin coordenadas (p. ej. venido de un enlace con solo el id): se busca en la caché de
            // lugares en vez de descartar el destino o dejar `destLon` a 0.0.
            dest.destPlaceId?.let { placeCache.get(it) }?.let { place ->
                Waypoint(place.position, place.name, placeId = place.id)
            }
        }
    }

    /** Nunca se calcula desde `LatLng(0.0, 0.0)`: si no hay última posición, se espera un fix con límite de tiempo. */
    private suspend fun fetchOrigin() {
        val fix = locationProvider.lastKnown()
            ?: withTimeoutOrNull(LOCATION_FIX_TIMEOUT_MS) { locationProvider.fixes().first() }
        if (fix != null) {
            origin = Waypoint(fix.position, context.getString(com.nothingmaps.core.ui.R.string.your_location), isCurrentLocation = true)
            _state.value = _state.value.copy(origin = origin)
        } else {
            _state.value = _state.value.copy(error = context.getString(R.string.planner_location_unavailable))
        }
        maybeCalculate()
    }

    private fun maybeCalculate() {
        val o = origin
        val d = destination
        syncTransit()
        if (o != null && d != null) startCalculation(o, d)
    }

    // ---- Transporte público ----

    private fun transitKey(): Pair<LatLng, LatLng>? {
        val o = origin ?: return null
        val d = destination ?: return null
        return o.position to d.position
    }

    /**
     * Tras cambiar origen o destino: los resultados de transporte de otro trayecto ya no valen. Con la pestaña
     * abierta se piden los nuevos; con otra pestaña solo se olvidan (se pedirán si se vuelve a tocar).
     */
    private fun syncTransit() {
        val key = transitKey()
        if (key == transitFor) return
        resetTransit()
        if (transitSelected && key != null) requestTransit() else rebuild()
    }

    private fun resetTransit() {
        transitJob?.cancel()
        transitJob = null
        transitFor = null
        transitStatus = TransitStatus.IDLE
        transitOptions = emptyList()
        transitCursor = null
        transitLoadingLater = false
        transitLaterFailed = false
        transitDetailId = null
    }

    private fun requestTransit() {
        val key = transitKey() ?: return
        resetTransit()
        transitFor = key
        transitStatus = TransitStatus.LOADING
        rebuild()
        transitJob = viewModelScope.launch {
            val result = planSafely(TransitPlanRequest(from = key.first, to = key.second))
            if (transitFor != key) return@launch
            result.fold(
                onSuccess = { plan ->
                    transitOptions = distinctOptions(emptyList(), plan.itineraries)
                    transitCursor = plan.laterCursor
                    transitStatus = if (transitOptions.isEmpty()) TransitStatus.EMPTY else TransitStatus.READY
                },
                onFailure = { transitStatus = TransitStatus.ERROR },
            )
            rebuild()
        }
    }

    private fun requestTransitLater() {
        val key = transitFor ?: return
        val cursor = transitCursor ?: return
        if (transitStatus != TransitStatus.READY || transitLoadingLater) return
        transitLoadingLater = true
        transitLaterFailed = false
        rebuild()
        transitJob = viewModelScope.launch {
            val result = planSafely(TransitPlanRequest(from = key.first, to = key.second, cursor = cursor))
            if (transitFor != key) return@launch
            transitLoadingLater = false
            result.fold(
                onSuccess = { plan ->
                    val before = transitOptions.size
                    transitOptions = distinctOptions(transitOptions, plan.itineraries)
                    // Una página vacía con el mismo cursor no avanza: se quita el botón en vez de repetir lo mismo.
                    transitCursor = plan.laterCursor?.takeIf { transitOptions.size > before || it != cursor }
                },
                onFailure = { transitLaterFailed = true },
            )
            rebuild()
        }
    }

    /** Las que ya había y, detrás, las nuevas que no estaban (una página «más tarde» puede repetir la última). */
    private fun distinctOptions(old: List<TransitItinerary>, new: List<TransitItinerary>): List<TransitItinerary> {
        val seen = old.mapTo(HashSet()) { transitMapper.id(it) }
        return old + new.filter { it.legs.isNotEmpty() && seen.add(transitMapper.id(it)) }
    }

    private suspend fun planSafely(request: TransitPlanRequest) = try {
        transitRepository.plan(request)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun transitSheet(): TransitSheetUi {
        val best = transitMapper.best(transitOptions)
        val detail = transitDetailId?.let { id -> transitOptions.firstOrNull { transitMapper.id(it) == id } }
        return TransitSheetUi(
            status = transitStatus,
            options = transitOptions.map { transitMapper.option(it) },
            highlightedId = best?.let { transitMapper.id(it) },
            canLoadLater = transitStatus == TransitStatus.READY && transitCursor != null,
            loadingLater = transitLoadingLater,
            laterFailed = transitLaterFailed,
            detail = detail?.let {
                transitMapper.detail(
                    itinerary = it,
                    originName = origin?.name ?: context.getString(com.nothingmaps.core.ui.R.string.your_location),
                    destinationName = destination?.name.orEmpty(),
                )
            },
        )
    }

    /** La opción que se ve en el mapa: la abierta o, con la lista, la más rápida. */
    private fun transitOnMap(): TransitItinerary? =
        transitDetailId?.let { id -> transitOptions.firstOrNull { transitMapper.id(it) == id } } ?: transitMapper.best(transitOptions)

    private fun startCalculation(o: Waypoint, d: Waypoint) {
        calcJob?.cancel()
        enrichJob?.cancel()
        calcJob = viewModelScope.launch {
            calculateRoutes(o, d).collect { map ->
                cached = mergeEnrichment(cached, map)
                rebuild()
                val active = cached[_state.value.mode]
                if (active?.status == ModeStatus.Lista && active.routes.isNotEmpty()) {
                    enrichActiveIfNeeded()
                    // Búsqueda por voz (F10): el destino elegido llega con autoStart y se navega sin tocar «Iniciar».
                    if (dest.autoStart && !autoStarted) {
                        autoStarted = true
                        onEvent(PlannerEvent.StartClicked)
                    }
                }
            }
        }
    }

    /**
     * Antes de sustituir la caché por la nueva emisión, conserva la altimetría/atributos ya
     * enriquecidos de una ruta que sigue siendo la misma (mismo `id`): si no, cada nueva emisión de
     * `calculateRoutes` (p. ej. al recalcular) los perdía y se repetía la petición `/height`.
     */
    private fun mergeEnrichment(old: Map<TravelMode, ModeRoutes>, new: Map<TravelMode, ModeRoutes>): Map<TravelMode, ModeRoutes> =
        new.mapValues { (mode, modeRoutes) ->
            val oldById = old[mode]?.routes?.associateBy { it.id } ?: return@mapValues modeRoutes
            val merged = modeRoutes.routes.map { route ->
                val previous = oldById[route.id]
                if (previous != null && route.attributes == null && previous.attributes != null) {
                    route.copy(attributes = previous.attributes, elevation = route.elevation ?: previous.elevation)
                } else {
                    route
                }
            }
            modeRoutes.copy(routes = merged)
        }

    private fun enrichActiveIfNeeded() {
        val mode = _state.value.mode
        if (mode == TravelMode.COCHE) return
        val routes = cached[mode]?.routes ?: return
        val principal = routes.firstOrNull() ?: return
        if (principal.attributes != null && (mode != TravelMode.BICI || principal.elevation != null)) return
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            val enriched = enrichRoute(principal)
            // La ruta principal pudo cambiar mientras se enriquecía (nuevo cálculo, modo distinto):
            // si ya no coincide el id, se descarta en vez de pisar el resultado nuevo.
            val currentRoutes = cached[mode]?.routes ?: return@launch
            if (currentRoutes.firstOrNull()?.id != principal.id) return@launch
            val updatedRoutes = listOf(enriched) + currentRoutes.drop(1)
            cached = cached + (mode to ModeRoutes(mode, ModeStatus.Lista, updatedRoutes))
            rebuild()
        }
    }

    private fun rebuild() {
        val mode = _state.value.mode
        val tabs = TravelMode.entries.associateWith { m ->
            val entry = cached[m]
            ModeTabUi(timeLabel = (entry?.status as? ModeStatus.Lista)?.let { entry.routes.firstOrNull()?.let { r -> format.duration(r.durationS) } })
        }
        val active = cached[mode]
        val routes = active?.routes.orEmpty()
        val principal = routes.firstOrNull()

        val transitShown = if (transitSelected) transitOnMap() else null
        val routesOnMap = if (transitSelected) {
            transitShown?.let { transitMapper.mapRoutes(it) }.orEmpty()
        } else routes.mapIndexed { i, r ->
            RouteDisplay(
                id = "$mode-$i",
                mode = r.mode,
                geometry = r.geometry,
                role = if (i == 0) RouteRole.PRINCIPAL else RouteRole.ALTERNATIVA,
                bubble = format.duration(r.durationS),
            )
        }

        val offline = active?.status is ModeStatus.Error && (active.status as ModeStatus.Error).error is RoutingError.SinConexion
        val otherError = active?.status is ModeStatus.Error && !offline

        _state.value = _state.value.copy(
            origin = origin,
            destination = destination,
            tabs = tabs,
            routesOnMap = routesOnMap,
            header = principal?.let { PlannerHeaderUi(minutes = format.minutes(it.durationS).toString(), mode = mode) },
            meta = principal?.let {
                val arrival = format.arrival(System.currentTimeMillis(), it.durationS, ZoneId.systemDefault())
                if (mode == TravelMode.COCHE) {
                    context.getString(R.string.planner_meta_arrival, format.distance(it.lengthM), arrival)
                } else {
                    val ascent = it.elevation?.ascentM
                    if (ascent != null) {
                        context.getString(R.string.planner_meta_ascent, format.distance(it.lengthM), format.elevationDelta(ascent))
                    } else {
                        format.distance(it.lengthM)
                    }
                }
            },
            alternative = if (mode == TravelMode.COCHE && routes.size > 1) {
                val alt = routes[1]
                AlternativeUi(timeLabel = format.duration(alt.durationS), distanceLabel = format.distance(alt.lengthM))
            } else null,
            firstSteps = if (mode == TravelMode.PIE) {
                principal?.maneuvers?.take(2)?.map { StepUi(it.kind, it.instruction, format.distance(it.distanceM)) }.orEmpty()
            } else emptyList(),
            tags = if (mode == TravelMode.PIE) {
                principal?.let { routeTags(it) }?.map { tag ->
                    RouteTagUi(tagText(tag), tagIcon(tag.kind))
                }.orEmpty()
            } else emptyList(),
            elevation = if (mode == TravelMode.BICI && principal?.elevation != null) {
                val e = principal.elevation!!
                ElevationUi(
                    heights = e.samples.map { it.elevationM.toFloat() },
                    minLabel = format.distanceParts(e.minM, com.nothingmaps.core.model.Units.KM).first,
                    maxLabel = format.distanceParts(e.maxM, com.nothingmaps.core.model.Units.KM).first,
                    gainLabel = format.elevationDelta(e.ascentM),
                    lossLabel = format.elevationDelta(-e.descentM),
                    maxGradeLabel = format.grade(e.maxGradePct),
                    bikeLaneKmLabel = format.distance(principal.attributes?.segments
                        ?.filter { it.use == com.nothingmaps.core.model.EdgeUse.CARRIL_BICI }
                        ?.sumOf { it.endM - it.startM } ?: 0.0),
                )
            } else null,
            offline = offline && !transitSelected,
            error = if (otherError && !transitSelected) context.getString(R.string.planner_no_route) else null,
            canStart = active?.status == ModeStatus.Lista && !transitSelected,
            transitSelected = transitSelected,
            transitTab = com.nothingmaps.core.ui.model.ModeTabUi(
                timeLabel = transitMapper.best(transitOptions)?.takeIf { transitStatus == TransitStatus.READY }?.let { transitMapper.tabLabel(it) },
            ),
            transit = transitSheet(),
            mapFitKey = if (transitSelected) transitShown?.let { "transit:" + transitMapper.id(it) } else null,
        )
    }

    private fun tagText(tag: com.nothingmaps.core.model.RouteTag): String {
        val label = when (tag.kind) {
            com.nothingmaps.core.model.RouteTagKind.SENDERO -> context.getString(R.string.tag_sendero)
            com.nothingmaps.core.model.RouteTagKind.ESCALERAS -> context.getString(R.string.tag_escaleras)
            com.nothingmaps.core.model.RouteTagKind.EMPEDRADO -> context.getString(R.string.tag_empedrado)
            com.nothingmaps.core.model.RouteTagKind.CARRIL_BICI -> context.getString(R.string.tag_carril_bici)
            com.nothingmaps.core.model.RouteTagKind.SIN_ASFALTAR -> context.getString(R.string.tag_sin_asfaltar)
        }
        val distanceM = tag.distanceM
        return if (distanceM != null) "$label ${format.distance(distanceM)}" else label
    }

    private fun tagIcon(kind: com.nothingmaps.core.model.RouteTagKind): Int? = when (kind) {
        com.nothingmaps.core.model.RouteTagKind.SENDERO -> com.nothingmaps.core.ui.icons.NIcons.monte
        com.nothingmaps.core.model.RouteTagKind.ESCALERAS -> com.nothingmaps.core.ui.icons.NIcons.escaleras
        else -> null
    }

    fun onEvent(event: PlannerEvent) {
        when (event) {
            is PlannerEvent.ModeSelected -> {
                transitSelected = false
                _state.value = _state.value.copy(mode = event.m)
                rebuild()
                enrichActiveIfNeeded()
            }
            PlannerEvent.TransitSelected -> {
                transitSelected = true
                // Primera vez (o tras un fallo, o con otro trayecto): se pide. Si ya hay resultado de este trayecto, no.
                val key = transitKey()
                if (key != null && (key != transitFor || transitStatus == TransitStatus.ERROR || transitStatus == TransitStatus.IDLE)) {
                    requestTransit()
                } else {
                    rebuild()
                }
            }
            is PlannerEvent.TransitOptionClicked -> {
                if (transitOptions.any { transitMapper.id(it) == event.id }) {
                    transitDetailId = event.id
                    rebuild()
                }
            }
            PlannerEvent.TransitDetailClosed -> {
                transitDetailId = null
                rebuild()
            }
            PlannerEvent.TransitLater -> requestTransitLater()
            PlannerEvent.TransitRetry -> if (transitSelected) requestTransit()
            PlannerEvent.AlternativeChosen -> {
                if (transitSelected) return
                val routes = cached[TravelMode.COCHE]?.routes ?: return
                if (routes.size > 1) {
                    val swapped = listOf(routes[1], routes[0]) + routes.drop(2)
                    cached = cached + (TravelMode.COCHE to ModeRoutes(TravelMode.COCHE, ModeStatus.Lista, swapped))
                    rebuild()
                }
            }
            PlannerEvent.Swap -> {
                val o = origin
                val d = destination
                origin = d
                destination = o
                maybeCalculate()
            }
            PlannerEvent.OriginClicked -> {
                pickForOrigin = true
                emit(PlannerEffect.OpenSearch(SearchPurpose.ORIGEN_PLANIFICADOR))
            }
            PlannerEvent.DestinationClicked -> {
                pickForOrigin = false
                emit(PlannerEffect.OpenSearch(SearchPurpose.DESTINO_PLANIFICADOR))
            }
            is PlannerEvent.PlacePicked -> {
                val place = placeCache.get(event.placeId) ?: return
                val waypoint = Waypoint(place.position, place.name, placeId = place.id)
                if (pickForOrigin) origin = waypoint else destination = waypoint
                maybeCalculate()
            }
            is PlannerEvent.DestinationDragged -> {
                // El nombre anterior ya no vale en el punto nuevo: coordenadas al momento y nombre legible (G.16).
                destination = Waypoint(event.p, CoordsFormat.format(event.p))
                resolveDestinationName(event.p)
                maybeCalculate()
            }
            is PlannerEvent.PoiTapped -> {
                val poi = event.poi
                val place = Place(
                    id = PlaceIds.geo(poi.position),
                    name = poi.name.ifBlank { CoordsFormat.format(poi.position) },
                    position = poi.position,
                    kind = PlaceKind.POI,
                    category = poi.category,
                )
                placeCache.put(place)
                destination = Waypoint(place.position, place.name, placeId = place.id)
                if (poi.name.isBlank()) resolveDestinationName(poi.position)
                maybeCalculate()
            }
            is PlannerEvent.UserMarkerTapped -> {
                viewModelScope.launch {
                    val marker = safely { userMarkers.get(event.id) } ?: return@launch
                    val place = marker.toPlace(fallbackName = markerDisplayName(marker))
                    placeCache.put(place)
                    destination = Waypoint(marker.position, place.name, placeId = place.id)
                    rebuild()
                    maybeCalculate()
                    if (marker.name == null && marker.address == null) resolveDestinationName(marker.position)
                }
            }
            is PlannerEvent.SavedPinTapped -> {
                viewModelScope.launch {
                    val saved = safely { savedPlaces.get(event.placeId) } ?: return@launch
                    placeCache.put(saved.place)
                    destination = Waypoint(saved.place.position, saved.place.name, placeId = saved.place.id)
                    rebuild()
                    maybeCalculate()
                }
            }
            PlannerEvent.SaveDestinationClicked -> {
                val place = destinationPlace() ?: return
                dismissToast()
                saveController.quickToggle(place)
            }
            PlannerEvent.ToastActionClicked -> {
                val action = _state.value.toast?.action ?: return
                dismissToast()
                val place = destinationPlace() ?: return
                when (action) {
                    PlannerToastAction.CAMBIAR -> saveController.open(place)
                    PlannerToastAction.DESHACER -> saveController.quickToggle(place)
                }
            }
            PlannerEvent.ChangeListsClicked -> {
                dismissToast()
                destinationPlace()?.let { saveController.open(it) }
            }
            is PlannerEvent.ListToggled -> saveController.toggleList(event.id)
            is PlannerEvent.SpecialToggled -> saveController.toggleSpecial(event.kind)
            PlannerEvent.NewListClicked -> _state.value = _state.value.copy(newListDialog = true)
            is PlannerEvent.NewList -> {
                _state.value = _state.value.copy(newListDialog = false)
                event.name.trim().takeIf { it.isNotEmpty() }?.let { saveController.newList(it) }
            }
            PlannerEvent.NewListDismissed -> _state.value = _state.value.copy(newListDialog = false)
            PlannerEvent.ListsConfirmed -> saveController.confirm()
            PlannerEvent.SaveSheetDismissed -> saveController.dismiss()
            PlannerEvent.StartClicked -> {
                if (transitSelected) return
                val route = activeRoute() ?: return
                routeSelectionStore.set(RouteSelection(route, cached[_state.value.mode]?.routes.orEmpty().drop(1), destination?.name.orEmpty()))
                navigationSessionController.start(route)
                emit(PlannerEffect.OpenNavigation)
            }
            PlannerEvent.StepsClicked -> {
                if (transitSelected) return
                val route = activeRoute() ?: return
                routeSelectionStore.set(RouteSelection(route, cached[_state.value.mode]?.routes.orEmpty().drop(1), destination?.name.orEmpty()))
                emit(PlannerEffect.OpenSteps)
            }
            PlannerEvent.Retry -> {
                // Si nunca llegó la ubicación, reintenta el fix antes que el cálculo de ruta.
                if (origin == null) viewModelScope.launch { fetchOrigin() } else maybeCalculate()
            }
            PlannerEvent.Back -> emit(PlannerEffect.Close)
        }
    }

    private fun activeRoute(): Route? = cached[_state.value.mode]?.routes?.firstOrNull()

    private fun emit(effect: PlannerEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }

    private companion object {
        const val LOCATION_FIX_TIMEOUT_MS = 8_000L
        const val TOAST_MS = 4_000L
    }
}
