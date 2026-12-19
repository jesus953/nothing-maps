package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingRepository

/** `RoutingRepository` de prueba para el motor (T6.1): [responder] decide la respuesta a cada recálculo. */
class FakeRoutingRepository(private val responder: (RouteRequest) -> Result<List<Route>>) : RoutingRepository {
    var lastRequest: RouteRequest? = null
        private set
    var callCount: Int = 0
        private set

    override suspend fun routes(request: RouteRequest): Result<List<Route>> {
        lastRequest = request
        callCount++
        return responder(request)
    }

    override suspend fun elevation(route: Route): Result<ElevationProfile> =
        error("FakeRoutingRepository.elevation no se usa en los tests del motor")

    override suspend fun attributes(route: Route): Result<RouteAttributes> =
        error("FakeRoutingRepository.attributes no se usa en los tests del motor")

    override suspend fun elevationFor(geometry: List<com.nothingmaps.core.model.LatLng>): Result<ElevationProfile> =
        error("FakeRoutingRepository.elevationFor no se usa en los tests del motor")
}
