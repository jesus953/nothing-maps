package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import javax.inject.Inject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Calcula los tres modos en paralelo (brief SS9.4: al tocar "Cómo llegar") y emite el mapa completo de estado cada
 * vez que llega un modo, para que la UI pinte "— min" en los que aun no han terminado. Coche pide `alternates = 1`.
 * Si un modo falla, los demas siguen llegando (T3.4).
 */
class CalculateRoutesUseCase @Inject constructor(
    private val routing: RoutingRepository,
    private val prefs: AppPreferences,
) {
    operator fun invoke(origin: Waypoint, destination: Waypoint): Flow<Map<TravelMode, ModeRoutes>> = channelFlow {
        val mutex = Mutex()
        val state = TravelMode.entries.associateWith { ModeRoutes(it, ModeStatus.Calculando, emptyList()) }.toMutableMap()
        send(state.toMap())
        val options = prefs.routeOptions.first()

        coroutineScope {
            TravelMode.entries.forEach { mode ->
                launch {
                    val alternates = if (mode == TravelMode.COCHE) 1 else 0
                    val request = RouteRequest(origin, destination, mode, options, alternates = alternates)
                    val result = routing.routes(request)
                    val modeRoutes = result.fold(
                        onSuccess = { routes -> ModeRoutes(mode, ModeStatus.Lista, routes) },
                        onFailure = { e -> ModeRoutes(mode, ModeStatus.Error(errorOf(e)), emptyList()) },
                    )
                    mutex.withLock {
                        state[mode] = modeRoutes
                        send(state.toMap())
                    }
                }
            }
        }
    }

    private fun errorOf(e: Throwable): RoutingError = (e as? RoutingException)?.error ?: RoutingError.Servidor(-1)
}
