package com.nothingmaps.feature.navigation.ui.navigation

import com.nothingmaps.core.i18n.tr
import com.nothingmaps.feature.navigation.voice.NavVoice
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.SpeedCameraKind
import com.nothingmaps.core.model.RadarFeed
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LocationSimulation
import com.nothingmaps.core.model.NoopLocationSimulation
import com.nothingmaps.core.model.ContextHint
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.feature.navigation.service.AndroidNavigationSessionController
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.navigation.trip.TripEndUi
import com.nothingmaps.feature.navigation.trip.TripTracker
import com.nothingmaps.feature.navigation.trip.tripTraceUi
import com.nothingmaps.feature.navigation.trip.toStats
import com.nothingmaps.feature.navigation.trip.toTripElevationUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MAX_ZOOM_OVERRIDE = 2.0
private const val ZOOM_STEP = 1.0

/**
 * ViewModel de la navegación guiada (T6.3, plan §2.7): sin argumentos, observa
 * `NavigationEngine.state` (D-28, el motor es `@Singleton` y lo alimenta [NavigationService]).
 * Añade el estado de cámara que no vive en el motor (seguir/libre, zoom manual de los FABs) y el fin de ruta:
 *
 * - Al llegar, al cerrar (botón o atrás) o si la sesión se para desde fuera (acción «Salir» de la notificación), la
 *   sesión se para (servicio y GPS fuera) y, si se llegó o se hicieron ≥ 200 m, la pantalla se congela en el último
 *   estado y la hoja muestra el resumen de [TripTracker]; si no, se sale directamente.
 * - En bici y a pie se pide la altimetría de la traza real; mientras llega (o si falla) esa parte no se muestra. El
 *   mapa del resumen enseña la traza completa recorrida y encuadra toda ([TripEndUi.trace]), también en coche (sin altimetría).
 * - Cada viaje con resumen se guarda en el historial ([TripArchiver], D-41), con la altimetría cuando llega.
 *
 * El seguimiento del motor va en `init` (no en [uiState], que se para sin pantalla): la llegada se detecta aunque la
 * app esté en segundo plano.
 */
@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val engine: NavigationEngine,
    private val sessionController: AndroidNavigationSessionController,
    private val tripTracker: TripTracker,
    private val simulation: LocationSimulation,
    private val radar: RadarFeed,
    private val navVoice: NavVoice,
) : ViewModel() {

    /** Mandos de depuración (D-13): solo si hay simulación de verdad (builds depurables). */
    private val debugControls = simulation !== NoopLocationSimulation

    private val format = FormatUseCase()
    private val zone: ZoneId = ZoneId.systemDefault()

    private val cameraState = MutableStateFlow(CameraUiState())
    private val frozenState = MutableStateFlow<NavigationState?>(null)
    private val tripEnd = MutableStateFlow<TripEndUi?>(null)
    private var lastActive: NavigationState? = null
    private var finished = false

    /** Mini velocímetro: con cada fix y cada segundo (caduca a los 3 s sin fixes). */
    private val miniSpeed: Flow<Int?> = combine(tripTracker.speedKmh, secondsTicker()) { _, _ -> tripTracker.speedAt() }
        .distinctUntilChanged()

    val uiState: StateFlow<NavigationUiState> =
        combine(engine.state, frozenState, cameraState, tripEnd, miniSpeed) { live, frozen, camera, end, miniSpeed ->
            (frozen ?: live).toUiState(format, zone, camera).copy(
                tripEnd = end,
                debugControls = debugControls,
                miniSpeedKmh = miniSpeed,
            )
        }.combine(combine(radar.alert, radar.cameras, ::Pair)) { ui, (alert, cameras) ->
            // Los radares los calcula el RadarController de alcance de aplicación (A1: también para el coche).
            when {
                ui.tripEnd != null || ui.mode != TravelMode.COCHE -> ui
                alert == null -> ui.copy(radarCameras = cameras)
                else -> ui.copy(
                    radarText = radarText(alert, format),
                    radarOverLimit = alert.overLimit,
                    radarLimitKmh = alert.limitKmh,
                    radarCameras = cameras,
                )
            }
        }.combine(navVoice.muted) { ui, muted -> ui.copy(voiceMuted = muted) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NavigationUiState())

    private val _effects = Channel<NavUiEffect>(Channel.BUFFERED)
    val effects: Flow<NavUiEffect> = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            engine.state.collect { state ->
                if (finished) return@collect
                when {
                    state.arrived -> {
                        lastActive = state
                        finishTrip(arrived = true)
                    }
                    state.phase == NavPhase.INACTIVA -> {
                        // Parada desde fuera (notificación) → resumen; sin sesión al entrar (p. ej. tras morir el
                        // proceso) → fuera.
                        if (lastActive != null) finishTrip(arrived = false) else exit()
                    }
                    else -> lastActive = state
                }
            }
        }
    }

    fun onEvent(event: NavUiEvent) {
        when (event) {
            NavUiEvent.Close, NavUiEvent.Back -> if (tripEnd.value != null) exit() else finishTrip(arrived = false)
            NavUiEvent.SummaryClosed -> exit()
            NavUiEvent.VoiceToggled -> navVoice.toggleMute()
            NavUiEvent.CardClicked -> if (tripEnd.value == null) _effects.trySend(NavUiEffect.OpenSteps)
            NavUiEvent.MapMovedByUser -> cameraState.value = cameraState.value.copy(following = false)
            NavUiEvent.Recenter -> cameraState.value = CameraUiState(following = true, zoomOverrideDelta = 0.0)
            NavUiEvent.ZoomIn -> cameraState.value = cameraState.value.copy(
                zoomOverrideDelta = (cameraState.value.zoomOverrideDelta + ZOOM_STEP).coerceIn(-MAX_ZOOM_OVERRIDE, MAX_ZOOM_OVERRIDE),
            )
            NavUiEvent.ZoomOut -> cameraState.value = cameraState.value.copy(
                zoomOverrideDelta = (cameraState.value.zoomOverrideDelta - ZOOM_STEP).coerceIn(-MAX_ZOOM_OVERRIDE, MAX_ZOOM_OVERRIDE),
            )
            NavUiEvent.DebugToggleSimulation -> if (debugControls) {
                if (simulation.enabled.value) simulation.disable() else simulation.enable()
                val on = simulation.enabled.value
                _effects.trySend(NavUiEffect.DebugMessage(if (on) "Ubicación simulada: activada" else "Ubicación simulada: desactivada"))
            }
            NavUiEvent.DebugInjectDetour -> if (debugControls) {
                // Desvío del contrato LocationSimulation (D-38): no-op en release.
                val ok = simulation.injectDeviation()
                _effects.trySend(NavUiEffect.DebugMessage(if (ok) "Desvío de 60 m durante 12 s" else "Activa antes la ubicación simulada"))
            }
        }
    }

    /**
     * Fin de la sesión: lo hace el controlador ([AndroidNavigationSessionController.finish], idempotente, también
     * sin pantalla: al llegar con la app cerrada para y guarda solo); aquí solo se enseña su resultado.
     */
    private fun finishTrip(arrived: Boolean) {
        if (finished) return
        finished = true
        val result = sessionController.finish(arrived) ?: sessionController.finished.value
        if (result == null || !result.showSummary) {
            if (engine.state.value.phase != NavPhase.INACTIVA || sessionController.isActive.value) sessionController.stop()
            _effects.trySend(NavUiEffect.Exit)
            return
        }
        val summary = result.summary
        // La pantalla se congela en el último estado activo: al parar, el motor vuelve a INACTIVA.
        frozenState.value = result.last
        tripEnd.value = TripEndUi(
            arrived = result.arrived,
            stats = summary.toStats(format),
            trace = tripTraceUi(result.last.mode, summary.track),
        )
        val elevation = result.elevation
        if (elevation != null && result.last.mode != TravelMode.COCHE) {
            viewModelScope.launch {
                // Si falla: la parte de altimetría no aparece (§14, no bloquear).
                val profile = runCatching { elevation.await() }.getOrNull() ?: return@launch
                val ui = profile.toTripElevationUi(format) ?: return@launch
                tripEnd.update { it?.copy(elevation = ui) }
            }
        }
    }

    private fun exit() {
        finished = true
        if (engine.state.value.phase != NavPhase.INACTIVA || sessionController.isActive.value) sessionController.stop()
        _effects.trySend(NavUiEffect.Exit)
    }
}

private fun secondsTicker(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        kotlinx.coroutines.delay(1_000)
    }
}

private data class CameraUiState(val following: Boolean = true, val zoomOverrideDelta: Double = 0.0)

private fun NavigationState.toUiState(format: FormatUseCase, zone: ZoneId, camera: CameraUiState): NavigationUiState {
    val route = route
    val routesOnMap = if (route != null) {
        listOf(RouteDisplay(id = route.id, mode = route.mode, geometry = route.geometry, role = RouteRole.PRINCIPAL, traveledM = traveledM))
    } else {
        emptyList()
    }
    val hasArrived = arrived || phase == NavPhase.LLEGADA
    return NavigationUiState(
        mode = mode,
        phase = phase,
        maneuverKind = currentManeuver?.kind,
        distanceText = if (hasArrived) "" else format.distance(distanceToManeuverM),
        streetName = if (hasArrived) arrivedText() else currentManeuver?.let { m -> m.streetName?.takeIf { it.isNotBlank() } ?: m.instruction },
        nextManeuverKind = if (hasArrived) null else nextManeuver?.kind,
        // Sin nombre de vía, la indicación («Continúa recto»): solo la flecha en «LUEGO» no se entendía (repaso 8-oct).
        nextStreetName = if (hasArrived) null else nextManeuver?.let { m -> m.streetName?.takeIf { it.isNotBlank() } ?: m.instruction },
        recalculating = recalculating,
        warning = null, // TrafficIncidentsProvider (vacio, brief §9.5): sin incidencias hoy.
        contextPillText = contextHint?.let { hint -> contextPillText(hint, contextHintDistanceM, format) },
        speedKmh = speedKmh,
        speedLimitKmh = speedLimitKmh,
        arrivalTime = etaEpochMs?.let { format.clock(it, zone) } ?: "",
        summary = "${format.duration(remainingS).uppercase()} · ${format.distance(remainingM).uppercase()}",
        elevationHeights = null, // perfil de altimetria: lo trae `route.elevation` cuando EnrichRouteUseCase lo rellena.
        elevationProgressColumn = null,
        routesOnMap = routesOnMap,
        puckPosition = position,
        puckBearingDeg = bearingDeg,
        cameraFollowing = camera.following,
        zoomOverrideDelta = camera.zoomOverrideDelta,
        arrived = hasArrived,
    )
}

private fun arrivedText(): String = tr(es = "Has llegado", en = "You have arrived", pt = "Você chegou", ptPt = "Chegaste")

/**
 * «Radar 80 · 450 m», «Semáforo · 300 m», «Tramo 80 · 2,1 km» o, dentro, «Tramo · media 78 / 80 · 2,1 km»
 * (en inglés «Speed camera 80 · 450 m», «Red-light camera · 300 m», «Avg speed zone 80 · 2.1 km», «Zone · avg 78 / 80»).
 */
private fun radarText(alert: RadarAlert, format: FormatUseCase): String {
    val d = format.distance(alert.distanceM)
    val limit = alert.limitKmh?.let { " $it" } ?: ""
    return when {
        alert.inSection -> {
            val avg = "${alert.sectionAverageKmh ?: "—"}${alert.limitKmh?.let { " / $it" } ?: ""}"
            tr(es = "Tramo · media $avg · $d", en = "Zone · avg $avg · $d", pt = "Trecho · média $avg · $d", ptPt = "Troço · média $avg · $d")
        }
        alert.kind == SpeedCameraKind.SEMAFORO ->
            tr(es = "Semáforo · $d", en = "Red-light camera · $d", pt = "Radar de semáforo · $d")
        alert.kind == SpeedCameraKind.TRAMO ->
            tr(es = "Tramo$limit · $d", en = "Avg speed zone$limit · $d", pt = "Trecho$limit · $d", ptPt = "Troço$limit · $d")
        else -> tr(es = "Radar$limit · $d", en = "Speed camera$limit · $d", pt = "Radar$limit · $d")
    }
}

private fun contextPillText(hint: ContextHint, distanceM: Double?, format: FormatUseCase): String = when (hint) {
    ContextHint.ESCALERAS_PROXIMAS -> if (distanceM != null) {
        val d = format.distance(distanceM)
        tr(es = "Escaleras en $d", en = "Stairs in $d", pt = "Escadas em $d", ptPt = "Escadas a $d")
    } else {
        tr(es = "Escaleras", en = "Stairs", pt = "Escadas")
    }
    ContextHint.SENDERO -> tr(es = "Sendero", en = "Trail", pt = "Trilha", ptPt = "Trilho")
    ContextHint.EMPEDRADO -> tr(es = "Empedrado", en = "Cobblestones", pt = "Paralelepípedo", ptPt = "Calçada")
}
