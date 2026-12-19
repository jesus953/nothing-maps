package com.nothingmaps.feature.auto.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.LocationSimulation
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationEvent
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Ruta de prueba Olmar → Nira (inventada, 1 900 m) con los casos límite de la tarjeta del coche: salida, giro a la
 * A-334, rotonda con 2.ª salida, cambio de sentido sin nombre de vía y llegada. El estado se calcula como el motor
 * (`DefaultNavigationEngine`): la maniobra actual es la primera con `offsetM` > lo recorrido.
 */
internal object CarNavFixtures {
    val start = LatLng(37.1524, -1.8945)
    val end = LatLng(37.2440, -1.8590)

    private fun m(kind: ManeuverKind, instruction: String, street: String?, offsetM: Double, lengthM: Double, exit: Int? = null) =
        Maneuver(
            kind = kind, instruction = instruction, streetName = street, distanceM = lengthM, durationS = lengthM / 15.0,
            point = start, offsetM = offsetM, shapeIndex = 0, bearingBefore = null, bearingAfter = null, exitNumber = exit,
        )

    val maneuvers = listOf(
        m(ManeuverKind.RECTO, "Sal por Calle Mayor", "Calle Mayor", 0.0, 600.0),
        m(ManeuverKind.DERECHA, "Gira a la derecha por A-334", "A-334", 600.0, 900.0),
        m(ManeuverKind.ROTONDA, "En la rotonda, toma la 2.ª salida hacia Avenida del Mar", "Avenida del Mar", 1_500.0, 300.0, exit = 2),
        m(ManeuverKind.CAMBIO_SENTIDO, "Cambia de sentido", null, 1_800.0, 100.0),
        m(ManeuverKind.LLEGADA, "Has llegado", null, 1_900.0, 0.0),
    )

    fun route(id: String = "r1") = Route(
        id = id,
        mode = TravelMode.COCHE,
        origin = Waypoint(start, "Mi ubicación", isCurrentLocation = true),
        destination = Waypoint(end, "Suimasa"),
        geometry = listOf(start, LatLng(37.20, -1.87), end),
        lengthM = 1_900.0,
        durationS = 190.0,
        legs = listOf(Leg(1_900.0, 190.0, 0..4)),
        maneuvers = maneuvers,
    )

    fun preparing(route: Route = route()) = NavigationState(
        phase = NavPhase.PREPARANDO, mode = route.mode, route = route, remainingM = route.lengthM, remainingS = route.durationS,
    )

    fun navigating(traveledM: Double, route: Route = route(), etaMs: Long? = 1_000_000L, recalculating: Boolean = false): NavigationState {
        val idx = route.maneuvers.indexOfFirst { it.offsetM > traveledM }.let { if (it < 0) route.maneuvers.lastIndex else it }
        val remainingM = route.lengthM - traveledM
        return NavigationState(
            phase = if (recalculating) NavPhase.RECALCULANDO else NavPhase.NAVEGANDO,
            mode = route.mode,
            route = route,
            currentManeuverIndex = idx,
            currentManeuver = route.maneuvers[idx],
            nextManeuver = route.maneuvers.getOrNull(idx + 1),
            distanceToManeuverM = route.maneuvers[idx].offsetM - traveledM,
            traveledM = traveledM,
            remainingM = remainingM,
            remainingS = route.durationS * remainingM / route.lengthM,
            etaEpochMs = etaMs,
            speedKmh = 54,
            speedLimitKmh = 80,
            position = start,
            bearingDeg = 30f,
            offRoute = recalculating,
            recalculating = recalculating,
        )
    }

    fun arrived(route: Route = route()) = navigating(route.lengthM - 5, route).copy(
        phase = NavPhase.LLEGADA, arrived = true, currentManeuverIndex = 4, currentManeuver = route.maneuvers[4],
        nextManeuver = null, distanceToManeuverM = 0.0, remainingM = 0.0, remainingS = 0.0,
    )
}

internal class FakeEngine : NavigationEngine {
    val mutableState = MutableStateFlow(NavigationState())
    override val state: StateFlow<NavigationState> = mutableState
    override val events: SharedFlow<NavigationEvent> = MutableSharedFlow()
    val fixes = mutableListOf<LocationFix>()
    override fun start(route: Route) {
        mutableState.value = CarNavFixtures.preparing(route)
    }
    override fun onFix(fix: LocationFix) {
        fixes += fix
    }
    override fun stop() {
        mutableState.value = NavigationState(phase = NavPhase.INACTIVA)
    }
}

internal class FakeSession(private val engine: FakeEngine) : NavigationSessionController {
    val active = MutableStateFlow(false)
    override val isActive: StateFlow<Boolean> = active
    var stops = 0
    override fun start(route: Route) {
        engine.start(route)
        active.value = true
    }
    override fun stop() {
        stops++
        engine.stop()
        active.value = false
    }
}

internal class FakeSimulation : LocationSimulation {
    override val enabled = MutableStateFlow(false)
    var enables = 0
    override fun enable() {
        enables++
        enabled.value = true
    }
    override fun disable() {
        enabled.value = false
    }
    override fun injectDeviation(meters: Double, seconds: Double): Boolean = false
}

internal class FakeLocation(private val fixList: List<LocationFix>, var permission: Boolean = true) : LocationProvider {
    var requests = 0
    override fun fixes(intervalMs: Long): Flow<LocationFix> {
        requests++
        return fixList.asFlow()
    }
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = fixList.lastOrNull()
    override fun hasPermission(): Boolean = permission
}
