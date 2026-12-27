package com.nothingmaps.feature.auto.preview

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RouteSelection
import com.nothingmaps.core.model.RouteSelectionStore
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.feature.auto.common.CarError
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Una opción de ruta en la vista previa (plan-auto.md §2.5): «18 min» / «15,2 km · Llegada 10:27» / «por A-7», y
 * [minutesText] (el héroe en Doto, como el planificador del móvil) y [distanceText] para la fila de alternativa.
 */
data class CarRouteOption(
    val routeId: String,
    val durationText: String,
    val detailText: String,
    val viaText: String?,
    val durationS: Long = 0,
    val minutesText: String = "",
    val distanceText: String = "",
)

data class CarRoutePreviewUiState(
    val destinationTitle: String = "",
    val loading: Boolean = true,
    val options: List<CarRouteOption> = emptyList(),
    val selected: Int = 0,
    val error: CarError? = null,
    /** Geometría de cada opción (en el mismo orden que [options]), para que la pantalla pinte [CarMapScene.Preview]
     *  sin que este presentador dependa de `androidx.car.app` ni de `:core-map`. */
    val routes: List<Route> = emptyList(),
)

sealed interface CarRoutePreviewEvent {
    /** Fila tocada en la lista o en el propio mapa (`CarMap.setOnRouteClick`): intercambia los roles (§5). */
    data class Selected(val index: Int) : CarRoutePreviewEvent
    data object Start : CarRoutePreviewEvent
    data object Retry : CarRoutePreviewEvent
}

sealed interface CarRoutePreviewEffect {
    data object Started : CarRoutePreviewEffect
}

/**
 * «ViewModel» de la vista previa del coche (plan-auto.md §2.5; Kotlin puro + `StateFlow`, sin `androidx.car.app`,
 * testable en JVM). Calcula con `RoutingRepository` directamente (D-32: solo coche, `alternates = 1`, no
 * `CalculateRoutesUseCase`, que pide los tres modos); «Iniciar» guarda la selección en [routeSelection] (para que
 * «Pasos» del móvil funcione, D-31) y arranca [session], el mismo singleton que ve `NothingCarSession` para poner la
 * pantalla de Navegación sola.
 */
class CarRoutePreviewPresenter(
    private val destination: Waypoint,
    destinationTitle: String,
    private val routing: RoutingRepository,
    private val location: LocationProvider,
    private val preferences: AppPreferences,
    private val routeSelection: RouteSelectionStore,
    private val session: NavigationSessionController,
    private val scope: CoroutineScope,
    private val format: FormatUseCase = FormatUseCase(),
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(CarRoutePreviewUiState(destinationTitle = destinationTitle))
    val state: StateFlow<CarRoutePreviewUiState> = _state.asStateFlow()

    private val _effects = Channel<CarRoutePreviewEffect>(Channel.BUFFERED)
    val effects: Flow<CarRoutePreviewEffect> = _effects.receiveAsFlow()

    init {
        load()
    }

    fun onEvent(event: CarRoutePreviewEvent) {
        when (event) {
            is CarRoutePreviewEvent.Selected -> select(event.index)
            CarRoutePreviewEvent.Start -> start()
            CarRoutePreviewEvent.Retry -> load()
        }
    }

    /** Fila/ruta tocada por su id (`CarMap.setOnRouteClick`): la misma acción que tocar la fila de la lista. */
    fun selectById(routeId: String) {
        val index = _state.value.routes.indexOfFirst { it.id == routeId }
        if (index >= 0) select(index)
    }

    private fun load() {
        _state.update { it.copy(loading = true, error = null, options = emptyList(), routes = emptyList(), selected = 0) }
        scope.launch {
            val fix = runCatching { location.lastKnown() }.getOrNull()
            if (fix == null) {
                _state.update { it.copy(loading = false, error = CarError.SIN_CONEXION) }
                return@launch
            }
            val origin = Waypoint(position = fix.position, name = "", isCurrentLocation = true)
            val options = runCatching { preferences.routeOptions.first() }.getOrDefault(RouteOptions())
            val request = RouteRequest(
                origin = origin,
                destination = destination,
                mode = TravelMode.COCHE,
                options = options,
                headingDeg = fix.bearingDeg,
                alternates = 1,
            )
            routing.routes(request)
                .onSuccess { routes ->
                    if (routes.isEmpty()) {
                        _state.update { it.copy(loading = false, error = CarError.SIN_RESULTADOS) }
                        return@onSuccess
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            error = null,
                            routes = routes,
                            options = routes.map(::toOption),
                            selected = 0,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(loading = false, error = CarError.SIN_CONEXION) }
                }
        }
    }

    private fun toOption(r: Route): CarRouteOption {
        val duration = format.duration(r.durationS)
        val arrival = format.arrival(clock(), r.durationS, zone)
        val distance = format.distance(r.lengthM)
        val detail = tr(es = "$distance · Llegada $arrival", en = "$distance · Arrival $arrival", pt = "$distance · Chegada $arrival")
        val via = r.maneuvers.firstOrNull { !it.streetName.isNullOrBlank() }?.streetName
            ?.let { tr(es = "por $it", en = "via $it", pt = "via $it") } ?: r.summaryName
        return CarRouteOption(
            routeId = r.id,
            durationText = duration,
            detailText = detail,
            viaText = via,
            durationS = r.durationS.toLong(),
            minutesText = format.minutes(r.durationS).toString(),
            distanceText = distance,
        )
    }

    private fun select(index: Int) {
        val st = _state.value
        if (index == st.selected || index !in st.options.indices) return
        _state.update { it.copy(selected = index) }
    }

    private fun start() {
        val st = _state.value
        val route = st.routes.getOrNull(st.selected) ?: return
        val alternatives = st.routes.filterIndexed { i, _ -> i != st.selected }
        routeSelection.set(RouteSelection(route, alternatives, st.destinationTitle))
        session.start(route)
        _effects.trySend(CarRoutePreviewEffect.Started)
    }
}
