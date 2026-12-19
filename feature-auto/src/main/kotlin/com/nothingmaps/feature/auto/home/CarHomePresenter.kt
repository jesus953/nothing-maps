package com.nothingmaps.feature.auto.home

import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.model.LocationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado de Inicio (plan-auto.md §2.5): mapa a sangre con el puck mientras hay permiso. */
data class CarHomeUiState(val hasPermission: Boolean, val puck: PuckMarker? = null)

sealed interface CarHomeEvent {
    /** Tira [Buscar]. */
    data object OpenSearch : CarHomeEvent

    /** El permiso se resolvió en otra pantalla ([fa.permission.CarPermissionScreen][com.nothingmaps.feature.auto.permission.CarPermissionScreen]); re-evalúa el seguimiento de posición. */
    data class PermissionResult(val granted: Boolean) : CarHomeEvent
}

sealed interface CarHomeEffect {
    data object NavigateToSearch : CarHomeEffect
}

/**
 * «ViewModel» de Inicio (plan-auto.md §2.5; Kotlin puro + `StateFlow`, sin `androidx.car.app`, testable en JVM).
 * [onStart]/[onStop] siguen al ciclo de vida STARTED de la pantalla (§2.5: «fixes de `LocationProvider` mientras la
 * pantalla está STARTED»): cada [onStart] vuelve a comprobar el permiso en vivo (no se fía del último valor) para que
 * conceder el permiso en el móvil y volver a Inicio (`CarPermissionScreen.onGranted` → `popToRoot`) reenganche el
 * puck sin depender de que alguien mande [CarHomeEvent.PermissionResult].
 */
class CarHomePresenter(
    private val location: LocationProvider,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(CarHomeUiState(hasPermission = location.hasPermission()))
    val state: StateFlow<CarHomeUiState> = _state.asStateFlow()

    private val _effects = Channel<CarHomeEffect>(Channel.BUFFERED)
    val effects: Flow<CarHomeEffect> = _effects.receiveAsFlow()

    private var fixJob: Job? = null

    fun onStart() {
        val granted = location.hasPermission()
        _state.update { it.copy(hasPermission = granted) }
        if (!granted) return
        fixJob?.cancel()
        fixJob = scope.launch {
            location.fixes().collect { fix ->
                _state.update {
                    it.copy(puck = PuckMarker(fix.position, fix.accuracyM, fix.bearingDeg, fix.speedMps))
                }
            }
        }
    }

    fun onStop() {
        fixJob?.cancel()
        fixJob = null
    }

    fun onEvent(event: CarHomeEvent) {
        when (event) {
            CarHomeEvent.OpenSearch -> _effects.trySend(CarHomeEffect.NavigateToSearch)
            is CarHomeEvent.PermissionResult -> {
                _state.update { it.copy(hasPermission = event.granted) }
                if (event.granted) onStart()
            }
        }
    }
}
