package com.nothingmaps.feature.navigation.ui.steps

import com.nothingmaps.core.i18n.tr
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.ShareDirectionsUseCase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteSelectionStore
import com.nothingmaps.core.nav.StepsDest
import com.nothingmaps.core.nav.StepsSource
import com.nothingmaps.core.ui.model.StepUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Indicaciones (T6.4, brief §9.7): la ruta viene del planificador (`RouteSelectionStore`) o de la
 * navegación en marcha (`NavigationEngine.state.route`), según [StepsDest.source]. «Iniciar» se
 * oculta si ya se está navegando (`NavigationSessionController.isActive`).
 */
@HiltViewModel
class StepsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val routeSelectionStore: RouteSelectionStore,
    private val engine: NavigationEngine,
    private val sessionController: NavigationSessionController,
) : ViewModel() {

    private val source = savedStateHandle.toRoute<StepsDest>().source
    private val format = FormatUseCase()
    private val share = ShareDirectionsUseCase(format)
    private val zone: ZoneId = ZoneId.systemDefault()

    private val currentRoute: StateFlow<Route?> = when (source) {
        StepsSource.PLANIFICADOR -> routeSelectionStore.selection.map { it?.route }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), routeSelectionStore.selection.value?.route)
        StepsSource.NAVEGACION -> engine.state.map { it.route }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), engine.state.value.route)
    }

    val uiState: StateFlow<StepsUiState> = combine(currentRoute, sessionController.isActive) { route, active ->
        route?.toUiState(format, zone, active) ?: StepsUiState()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StepsUiState())

    private val _effects = Channel<StepsEffect>(Channel.BUFFERED)
    val effects: Flow<StepsEffect> = _effects.receiveAsFlow()

    fun onEvent(event: StepsEvent) {
        when (event) {
            StepsEvent.Back -> _effects.trySend(StepsEffect.Back)
            StepsEvent.Start -> {
                currentRoute.value?.let { route ->
                    sessionController.start(route)
                    _effects.trySend(StepsEffect.OpenNavigation)
                }
            }
            StepsEvent.Share -> {
                currentRoute.value?.let { route ->
                    _effects.trySend(StepsEffect.ShareText(share(route, route.destination.name)))
                }
            }
        }
    }
}

private fun Route.toUiState(format: FormatUseCase, zone: ZoneId, navigationActive: Boolean): StepsUiState {
    val ascentLabel = elevation?.ascentM?.let { "+${Math.round(it)}" } ?: "—"
    val (distValue, distUnit) = format.distanceParts(lengthM)
    val arrival = format.clock(System.currentTimeMillis() + Math.round(durationS * 1000.0), zone)
    return StepsUiState(
        title = destination.name,
        subtitle = tr(es = "Desde tu ubicación", en = "From your location", pt = "Da sua localização", ptPt = "Da tua localização") +
            " · ${modeLabel(mode)}",
        mode = mode,
        summary = listOf(
            format.minutes(durationS).toString() to "MIN",
            distValue to distUnit.uppercase(),
            ascentLabel to "M",
            arrival to tr(es = "LLEGADA", en = "ARRIVAL", pt = "CHEGADA"),
        ),
        steps = maneuvers.map { m -> StepUi(kind = m.kind, text = m.instruction, distanceLabel = format.distance(m.distanceM)) },
        canStart = !navigationActive,
    )
}

private fun modeLabel(mode: com.nothingmaps.core.model.TravelMode): String = when (mode) {
    com.nothingmaps.core.model.TravelMode.COCHE -> tr(es = "coche", en = "car", pt = "carro")
    com.nothingmaps.core.model.TravelMode.PIE -> tr(es = "a pie", en = "walking", pt = "a pé")
    com.nothingmaps.core.model.TravelMode.BICI -> tr(es = "bici", en = "bike", pt = "bike", ptPt = "bicicleta")
}
