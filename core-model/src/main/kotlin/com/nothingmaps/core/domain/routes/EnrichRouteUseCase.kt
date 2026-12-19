package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Enriquece la ruta seleccionada (brief SS9.4): a pie/bici con altimetria + atributos (tags, SS9.4), en coche solo
 * atributos (limites de velocidad). Solo se llama para la ruta elegida, nunca para las tres en paralelo (D-25).
 */
class EnrichRouteUseCase @Inject constructor(
    private val routing: RoutingRepository,
) {
    suspend operator fun invoke(route: Route): Route = when (route.mode) {
        TravelMode.COCHE -> {
            val attributes = routing.attributes(route).getOrNull()
            if (attributes != null) route.copy(attributes = attributes) else route
        }
        TravelMode.PIE, TravelMode.BICI -> coroutineScope {
            val elevationDeferred = async { routing.elevation(route) }
            val attributesDeferred = async { routing.attributes(route) }
            val elevation = elevationDeferred.await().getOrNull()
            val attributes = attributesDeferred.await().getOrNull()
            route.copy(
                elevation = elevation ?: route.elevation,
                attributes = attributes ?: route.attributes,
            )
        }
    }
}
