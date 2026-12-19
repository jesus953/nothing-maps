package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.model.AnnounceStage
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavThresholds
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationEvent
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.Waypoint
import javax.inject.Inject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * `NavigationEngine` por defecto (T6.1, brief §10.4, D-28): proyecta cada fix sobre la geometría de la
 * ruta con ventana hacia delante (evita saltar al tramo de vuelta en una ida y vuelta, ver
 * [RouteGeometry.project]), calcula la maniobra actual/siguiente y su distancia, avisa una vez por
 * umbral y por maniobra, detecta desvío por muestras consecutivas (histéresis: una muestra dentro del
 * umbral reinicia el contador, así el ruido del GPS no dispara un recálculo), recalcula con
 * [routingRepository] desde la posición y el rumbo del último fix (con cooldown y reintento tras él si
 * falla), y decide la llegada. Usa siempre el tiempo de los fixes, nunca el reloj de pared: así los
 * tests con [TraceSimulator] son deterministas. `@Singleton`/`@ApplicationScope` los pone el módulo DI.
 *
 * Hilos: `onFix` llega del servicio y el resultado del recálculo de una corrutina de [scope]; todo cambio de estado
 * pasa por [lock] (nunca se suspende dentro), y cada `start`/`stop` abre una sesión nueva ([session]) para descartar
 * una respuesta tardía de Valhalla que, si no, repondría la ruta anterior tras parar o empezar otra navegación.
 *
 * Rumbo: sobre la ruta, el de la RUTA en el punto proyectado (el GPS parado o lento, y la ubicación simulada, no traen
 * `bearing`, y la cámara del coche no giraría); fuera de ruta, el del GPS (o el último conocido) como respaldo.
 */
class DefaultNavigationEngine @Inject constructor(
    private val routingRepository: RoutingRepository,
    private val scope: CoroutineScope,
) : NavigationEngine {

    private val _state = MutableStateFlow(NavigationState())
    override val state: StateFlow<NavigationState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<NavigationEvent>(replay = 0, extraBufferCapacity = 16)
    override val events: SharedFlow<NavigationEvent> = _events.asSharedFlow()

    private var routeGeometry: RouteGeometry? = null
    private var thresholds: NavThresholds = NavThresholds.forMode(com.nothingmaps.core.model.TravelMode.COCHE)
    private val announced = mutableSetOf<Pair<Int, AnnounceStage>>()
    private var offRouteCount = 0
    private var projectionHintIndex = 0
    private var strongOffCount = 0
    private var nextRerouteAtMs: Long? = null   // no se pide otro recálculo antes de este tiempo de fix
    private var rerouteFailures = 0
    private var rerouteInFlight = false
    private val lock = Any()
    private var session = 0L

    override fun start(route: Route): Unit = synchronized(lock) {
        session++
        routeGeometry = if (route.geometry.size >= 2) RouteGeometry(route.geometry) else null
        thresholds = NavThresholds.forMode(route.mode)
        announced.clear()
        offRouteCount = 0
        projectionHintIndex = 0
        strongOffCount = 0
        nextRerouteAtMs = null
        rerouteFailures = 0
        rerouteInFlight = false
        _state.value = NavigationState(
            phase = NavPhase.PREPARANDO,
            mode = route.mode,
            route = route,
            remainingM = route.lengthM,
            remainingS = route.durationS,
            remainingGeometry = route.geometry,
        )
        _events.tryEmit(NavigationEvent.Started(route))
    }

    override fun onFix(fix: LocationFix): Unit = synchronized(lock) { onFixLocked(fix) }

    private fun onFixLocked(fix: LocationFix) {
        val snapshot = _state.value
        if (snapshot.arrived) return
        val route = snapshot.route ?: return
        val geometry = routeGeometry ?: return

        // windowM generoso (por defecto 200 m en RouteGeometry): algunas rutas reales tienen un tramo recto de
        // varios cientos de metros sin puntos intermedios (autovia), y la ventana se ancla al INICIO del tramo
        // con la pista (D-x): si fuera mas estrecha que ese tramo, la pista se quedaria clavada en el y nunca
        // llegaria a ver el siguiente, por lejos que avance el vehiculo dentro de el.
        val projection = geometry.project(fix.position, fromIndexHint = projectionHintIndex, windowM = PROJECTION_WINDOW_M)
        projectionHintIndex = projection.segmentIndex
        val alongM = projection.alongM

        if (hasArrived(geometry, alongM, fix.position, route)) {
            applyArrival(snapshot, route, fix)
            return
        }

        val isOffSample = projection.offsetM > thresholds.offRouteM
        val wasOffRoute = snapshot.offRoute
        offRouteCount = if (isOffSample) offRouteCount + 1 else 0
        strongOffCount = if (isOffSample && isClearlyOff(fix, projection.offsetM, geometry.bearingAt(alongM))) strongOffCount + 1 else 0
        // Histéresis: muestras consecutivas (una dentro del umbral reinicia ambos contadores); el desvío claro y brusco
        // (muy lejos con buena precisión, o en sentido contrario) basta con dos y empieza el recálculo en ~1 s.
        val offRoute = offRouteCount >= thresholds.offRouteSamples || strongOffCount >= thresholds.strongOffRouteSamples
        val justTriggered = offRoute && !wasOffRoute

        val maneuvers = route.maneuvers
        val currentIdx = maneuvers.indexOfFirst { it.offsetM > alongM }.let { if (it < 0) maneuvers.lastIndex else it }
        val currentManeuver = maneuvers.getOrNull(currentIdx)
        val nextManeuver = maneuvers.getOrNull(currentIdx + 1)
        val distanceToManeuverM = currentManeuver?.let { (it.offsetM - alongM).coerceAtLeast(0.0) } ?: 0.0

        val speedMps = fix.speedMps?.toDouble() ?: estimatedSpeed(alongM, fix.timeMs)
        if (!offRoute) announceIfDue(route, currentIdx, currentManeuver, distanceToManeuverM, speedMps)

        val remainingM = (geometry.lengthM - alongM).coerceAtLeast(0.0)
        val progress = if (geometry.lengthM > 0.0) (alongM / geometry.lengthM).toFloat().coerceIn(0f, 1f) else 0f
        val remainingS = if (geometry.lengthM > 0.0) route.durationS * (remainingM / geometry.lengthM) else 0.0
        val (traveledGeometry, remainingGeometry) = geometry.split(alongM)
        val speedLimit = route.attributes?.segments?.firstOrNull { alongM >= it.startM && alongM < it.endM }?.speedLimitKmh

        _state.value = snapshot.copy(
            phase = if (offRoute) NavPhase.RECALCULANDO else NavPhase.NAVEGANDO,
            currentManeuverIndex = currentIdx,
            currentManeuver = currentManeuver,
            nextManeuver = nextManeuver,
            distanceToManeuverM = distanceToManeuverM,
            traveledM = alongM,
            remainingM = remainingM,
            remainingS = remainingS,
            etaEpochMs = fix.timeMs + Math.round(remainingS * 1000.0),
            speedKmh = fix.speedMps?.let { (it * 3.6).roundToInt() },
            speedLimitKmh = speedLimit,
            position = if (offRoute) fix.position else projection.point,
            bearingDeg = if (offRoute) fix.bearingDeg ?: snapshot.bearingDeg else geometry.bearingAt(alongM),
            accuracyM = fix.accuracyM,
            offRoute = offRoute,
            recalculating = offRoute,
            traveledGeometry = traveledGeometry,
            remainingGeometry = remainingGeometry,
            progress = progress,
        )

        if (justTriggered) _events.tryEmit(NavigationEvent.OffRoute)

        val cooldownElapsed = nextRerouteAtMs?.let { fix.timeMs >= it } ?: true
        if (offRoute && !rerouteInFlight && cooldownElapsed) attemptReroute(route, fix)
    }

    override fun stop(): Unit = synchronized(lock) {
        session++
        routeGeometry = null
        announced.clear()
        offRouteCount = 0
        strongOffCount = 0
        rerouteInFlight = false
        nextRerouteAtMs = null
        rerouteFailures = 0
        _state.value = NavigationState(phase = NavPhase.INACTIVA)
        _events.tryEmit(NavigationEvent.Stopped)
    }

    // ---- llegada (brief §10.4.5: s > L − 15 m o < 20 m del destino) ----

    private fun hasArrived(geometry: RouteGeometry, alongM: Double, position: LatLng, route: Route): Boolean {
        val distToDestinationM = haversineM(position, route.destination.position)
        return alongM > geometry.lengthM - thresholds.arrivalAlongM || distToDestinationM < thresholds.arrivalRadiusM
    }

    private fun applyArrival(snapshot: NavigationState, route: Route, fix: LocationFix) {
        val arrivalManeuver = route.maneuvers.lastOrNull { it.kind == ManeuverKind.LLEGADA } ?: route.maneuvers.lastOrNull()
        _state.value = snapshot.copy(
            phase = NavPhase.LLEGADA,
            arrived = true,
            offRoute = false,
            recalculating = false,
            currentManeuver = arrivalManeuver,
            nextManeuver = null,
            distanceToManeuverM = 0.0,
            traveledM = route.lengthM,
            remainingM = 0.0,
            remainingS = 0.0,
            etaEpochMs = fix.timeMs,
            speedKmh = fix.speedMps?.let { (it * 3.6).roundToInt() },
            position = fix.position,
            bearingDeg = routeGeometry?.let { it.bearingAt(it.lengthM) } ?: fix.bearingDeg ?: snapshot.bearingDeg,
            accuracyM = fix.accuracyM,
            traveledGeometry = route.geometry,
            remainingGeometry = emptyList(),
            progress = 1f,
        )
        _events.tryEmit(NavigationEvent.Arrived)
    }

    // ---- avisos: una vez por (maniobra, umbral), en orden LEJOS → CERCA → AHORA (brief §10.4.3) ----

    private fun announceIfDue(
        route: Route,
        maneuverIndex: Int,
        maneuver: com.nothingmaps.core.model.Maneuver?,
        distanceToManeuverM: Double,
        speedMps: Double,
    ) {
        if (maneuver == null) return
        thresholds.announceM.entries.sortedByDescending { it.value }.forEach { (stage, thresholdM) ->
            val key = maneuverIndex to stage
            // A la distancia fija o a la que se recorre en LEAD_S segundos, la que sea mayor: a 120 km/h el umbral fijo
            // dejaba «en cincuenta metros» para cuando quedaban veinte (la frase dura ~2,5 s = 80 m).
            val dueM = maxOf(thresholdM, speedMps * (LEAD_S[stage] ?: 0.0)).coerceAtMost(MAX_ANNOUNCE_M)
            if (distanceToManeuverM <= dueM && announced.add(key)) {
                _events.tryEmit(NavigationEvent.Announce(route.mode, maneuverIndex, maneuver, stage, distanceToManeuverM))
            }
        }
    }

    // ---- desvío y recálculo (brief §10.4.4, D-12: cooldown 5 s tras un recálculo, reintento a los 2 s, 4 s… si falla) ----

    private fun attemptReroute(route: Route, fix: LocationFix) {
        rerouteInFlight = true
        val request = RouteRequest(
            origin = Waypoint(fix.position, route.origin.name, isCurrentLocation = true),
            destination = route.destination,
            mode = route.mode,
            headingDeg = fix.bearingDeg,
        )
        val requestSession = session
        scope.launch {
            val result = try {
                routingRepository.routes(request)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            synchronized(lock) {
                // Parada o navegación nueva mientras Valhalla respondía: la respuesta ya no vale.
                if (requestSession != session) return@launch
                applyRerouteResult(result, fix)
            }
        }
    }

    private fun applyRerouteResult(result: Result<List<Route>>, fix: LocationFix) {
        rerouteInFlight = false
        if (_state.value.arrived) return   // se llegó mientras se recalculaba: la ruta nueva sobra
        val newRoute = result.getOrNull()?.firstOrNull()
        if (newRoute != null) {
            rerouteFailures = 0
            nextRerouteAtMs = fix.timeMs + thresholds.rerouteCooldownMs
            // Si mientras Valhalla respondía el usuario ya ha vuelto a la ruta (ruido o atajo), se queda con la suya.
            if (!_state.value.offRoute) return
            applyRerouted(newRoute)
            _events.tryEmit(NavigationEvent.Rerouted(newRoute))
        } else {
            // Fallo (sin red, 5xx, respuesta vacía): reintento rápido con espera creciente en lugar del cooldown entero.
            rerouteFailures++
            val backoffMs = minOf(thresholds.rerouteRetryBaseMs shl (rerouteFailures - 1).coerceAtMost(10), thresholds.rerouteRetryMaxMs)
            nextRerouteAtMs = fix.timeMs + backoffMs
            val error = (result.exceptionOrNull() as? RoutingException)?.error ?: RoutingError.Servidor(-1)
            // Sigue fuera de la ruta y va a reintentar: la tarjeta sigue diciendo «recalculando».
            _state.value = _state.value.copy(recalculating = _state.value.offRoute)
            _events.tryEmit(NavigationEvent.RerouteFailed(error))
        }
    }

    private fun applyRerouted(route: Route) {
        routeGeometry = if (route.geometry.size >= 2) RouteGeometry(route.geometry) else routeGeometry
        thresholds = NavThresholds.forMode(route.mode)
        announced.clear()
        offRouteCount = 0
        strongOffCount = 0
        projectionHintIndex = 0
        _state.value = _state.value.copy(
            phase = NavPhase.NAVEGANDO,
            route = route,
            offRoute = false,
            recalculating = false,
            remainingGeometry = route.geometry,
            traveledGeometry = emptyList(),
        )
    }

    /** Fuera de la ruta «sin lugar a dudas»: muy lejos con buena precisión, o en sentido contrario al de la ruta. */
    private fun isClearlyOff(fix: LocationFix, offsetM: Double, routeBearingDeg: Float): Boolean {
        val t = thresholds
        val accuracyOk = fix.accuracyM <= t.offRouteM * t.strongAccuracyFactor
        if (accuracyOk && offsetM > t.offRouteM * t.strongOffRouteFactor) return true
        val bearing = fix.bearingDeg ?: return false
        val speed = fix.speedMps ?: return false
        if (fix.accuracyM > t.offRouteM || speed < t.headingMinSpeedMps) return false
        return angleDiffDeg(bearing.toDouble(), routeBearingDeg.toDouble()) > t.oppositeHeadingDeg
    }

    private companion object {
        /** Antelación mínima de cada aviso en segundos a la velocidad actual (además del umbral en metros). */
        val LEAD_S = mapOf(AnnounceStage.LEJOS to 18.0, AnnounceStage.CERCA to 7.0, AnnounceStage.AHORA to 3.0)
        const val MAX_ANNOUNCE_M = 450.0 // la frase grabada más lejana es «en cuatrocientos metros»
        fun angleDiffDeg(a: Double, b: Double): Double {
            val d = Math.abs(a - b) % 360.0
            return if (d > 180.0) 360.0 - d else d
        }

        const val PROJECTION_WINDOW_M = 1_000.0
        const val EARTH_RADIUS_M = 6_371_000.0

        fun haversineM(a: LatLng, b: LatLng): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - min(1.0, h)))
        }
    }

    // ---- velocidad para los avisos cuando el fix no la trae (algunos chips, GPS simulado) ----
    private var lastAlongM = -1.0
    private var lastAlongMs = 0L
    private var estimatedSpeedMps = 0.0

    private fun estimatedSpeed(alongM: Double, timeMs: Long): Double {
        val dt = (timeMs - lastAlongMs) / 1000.0
        if (lastAlongM >= 0 && dt in 0.2..5.0 && alongM >= lastAlongM) {
            val v = (alongM - lastAlongM) / dt
            estimatedSpeedMps += (v - estimatedSpeedMps) * 0.5
        }
        lastAlongM = alongM
        lastAlongMs = timeMs
        return estimatedSpeedMps
    }

}
