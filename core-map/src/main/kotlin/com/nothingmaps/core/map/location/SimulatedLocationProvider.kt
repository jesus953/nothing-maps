package com.nothingmaps.core.map.location

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.domain.navigation.TraceSimulator
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.LocationSimulation
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlin.math.min

/**
 * Ubicación simulada de depuración (D-13, T9.3 de docs/plan-auto.md): recorre la ruta activa del motor con
 * [TraceSimulator] a 45 km/h en coche, 18 en bici y 5 a pie, desde el punto proyectado actual, un fix por segundo con
 * la hora real (el motor calcula la llegada con ella). Solo existe en builds depurables (ver `LocationModule`); la
 * elige [SwitchingLocationProvider] mientras [enabled] y haya ruta.
 *
 * - Recálculo: cuando el motor cambia de ruta, sigue desde la última posición simulada proyectada sobre la nueva.
 * - [injectDeviation] (contrato, móvil y coche): desplaza la posición 60 m a la derecha durante 12 s para provocar el
 *   desvío; se corta en cuanto llega la ruta recalculada.
 * - Los fixes se comparten ([shareIn]): el servicio y cualquier pantalla ven la misma posición.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SimulatedLocationProvider @Inject constructor(
    private val fused: FusedLocationProvider,
    private val engine: NavigationEngine,
) : LocationProvider, LocationSimulation {

    private val _enabled = MutableStateFlow(false)
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var detourUntilMs = 0L
    @Volatile private var detourLateralM = LocationSimulation.DEFAULT_DEVIATION_M
    @Volatile private var lastSimulated: LocationFix? = null
    @Volatile private var lastRouteId: String? = null

    /** Ruta activa del motor (cambia al recalcular; `null` sin sesión). */
    val activeRoute: Flow<Route?> = engine.state.map { it.route }.distinctUntilChangedBy { it?.id }

    private val shared: Flow<LocationFix> = activeRoute
        .flatMapLatest { route -> if (route == null) emptyFlow() else simulate(route) }
        .shareIn(scope, SharingStarted.WhileSubscribed(), replay = 0)

    init {
        // Fin de sesión: la próxima simulación arranca desde la ubicación real, no desde el final de la anterior.
        activeRoute.onEach { route ->
            if (route == null) {
                lastSimulated = null
                lastRouteId = null
                detourUntilMs = 0L
            }
        }.launchIn(scope)
    }

    override fun enable() {
        _enabled.value = true
    }

    override fun disable() {
        _enabled.value = false
        detourUntilMs = 0L
    }

    /** Desvío lateral de [meters] (a la derecha) durante [seconds]. Devuelve `false` si la simulación está apagada. */
    override fun injectDeviation(meters: Double, seconds: Double): Boolean {
        if (!_enabled.value) return false
        detourLateralM = meters
        detourUntilMs = System.currentTimeMillis() + Math.round(seconds * 1_000.0)
        return true
    }

    /** Fixes simulados sobre la ruta activa (vacío sin ruta). No mira [enabled]: eso lo decide [SwitchingLocationProvider]. */
    override fun fixes(intervalMs: Long): Flow<LocationFix> = shared

    override fun compassHeading(): Flow<Float> = fused.compassHeading()

    override suspend fun lastKnown(): LocationFix? = lastSimulated ?: fused.lastKnown()

    override fun hasPermission(): Boolean = fused.hasPermission()

    private fun simulate(route: Route): Flow<LocationFix> = flow {
        if (route.geometry.size < 2) return@flow
        val geometry = RouteGeometry(route.geometry)
        val simulator = TraceSimulator(geometry)
        val speedMps = speedFor(route.mode)
        val state = engine.state.value
        val previousRouteId = lastRouteId
        val previousFix = lastSimulated
        var along = when {
            // Recálculo: seguir desde donde iba la simulación, proyectado sobre la ruta nueva; el desvío termina.
            previousRouteId != null && previousRouteId != route.id && previousFix != null -> {
                detourUntilMs = 0L
                project(geometry, previousFix.position)
            }
            // Activada a mitad de ruta: desde el punto proyectado actual del motor.
            state.route?.id == route.id && state.position != null && !state.offRoute -> state.traveledM
            // Sesión nueva: desde la ubicación real (normalmente, el origen de la ruta).
            else -> fused.lastKnown()?.let { project(geometry, it.position) } ?: 0.0
        }
        lastRouteId = route.id
        while (true) {
            val now = System.currentTimeMillis()
            val moving = along < geometry.lengthM
            val lateral = if (now < detourUntilMs) detourLateralM else 0.0
            val fix = simulator.fixAt(along, speedMps = if (moving) speedMps else 0.0, timeMs = now, lateralOffsetM = lateral)
            lastSimulated = fix
            emit(fix)
            delay(TICK_MS)
            along = min(along + speedMps * TICK_MS / 1_000.0, geometry.lengthM)
        }
    }

    private fun project(geometry: RouteGeometry, p: LatLng): Double =
        geometry.project(p, fromIndexHint = 0, windowM = geometry.lengthM + 1.0).alongM

    private companion object {
        const val TICK_MS = 1_000L

        private fun debugKmh(): Double? = runCatching {
            val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            (get.invoke(null, "debug.nothingmaps.sim_kmh") as String).toDoubleOrNull()?.takeIf { it > 0 }
        }.getOrNull()

        fun speedFor(mode: TravelMode): Double = when (mode) {
            // Pedido del cliente (7-oct): la de depuración a 80; se cambia desde el PC sin reinstalar con
            // `adb shell setprop debug.nothingmaps.sim_kmh 200` (vacío o 0 = 80). Se lee en cada tick.
            TravelMode.COCHE -> (debugKmh() ?: 80.0) / 3.6
            TravelMode.BICI -> 18.0 / 3.6
            TravelMode.PIE -> 5.0 / 3.6
        }
    }
}
