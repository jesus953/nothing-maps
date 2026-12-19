package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

private class FakeEnrichRepository : RoutingRepository {
    override suspend fun routes(request: com.nothingmaps.core.model.RouteRequest) = error("no usado")

    override suspend fun elevation(route: Route) =
        Result.success(ElevationProfile(listOf(com.nothingmaps.core.model.ElevationSample(0.0, 10.0)), 10.0, 10.0, 0.0, 0.0, 0.0))

    override suspend fun attributes(route: Route) = Result.success(RouteAttributes(listOf(
        com.nothingmaps.core.model.RouteSegmentInfo(0.0, 100.0, com.nothingmaps.core.model.EdgeUse.SENDERO, true, false, null),
    )))

    override suspend fun elevationFor(geometry: List<com.nothingmaps.core.model.LatLng>) =
        Result.success(ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0))
}

class EnrichRouteUseCaseTest {

    private fun route(mode: TravelMode) = Route(
        id = "r", mode = mode,
        origin = Waypoint(LatLng(37.1524, -1.8945), "Olmar"),
        destination = Waypoint(LatLng(37.2436, -1.8591), "Nira"),
        geometry = listOf(LatLng(37.1524, -1.8945), LatLng(37.2436, -1.8591)),
        lengthM = 1_000.0, durationS = 600.0,
        legs = listOf(Leg(1_000.0, 600.0, 0..0)), maneuvers = emptyList(),
    )

    @Test
    fun pie_y_bici_salen_enriquecidos_con_altimetria_y_atributos() = runTest {
        val useCase = EnrichRouteUseCase(FakeEnrichRepository())

        val pie = useCase(route(TravelMode.PIE))
        assertNotNull(pie.elevation)
        assertNotNull(pie.attributes)

        val bici = useCase(route(TravelMode.BICI))
        assertNotNull(bici.elevation)
        assertNotNull(bici.attributes)
    }

    @Test
    fun coche_solo_sale_enriquecido_con_atributos_no_altimetria() = runTest {
        val useCase = EnrichRouteUseCase(FakeEnrichRepository())

        val coche = useCase(route(TravelMode.COCHE))

        assertNotNull(coche.attributes)
        assertNull(coche.elevation)
    }

    @Test
    fun si_falla_la_enriquecida_devuelve_la_ruta_original() = runTest {
        val failingRepo = object : RoutingRepository {
            override suspend fun routes(request: com.nothingmaps.core.model.RouteRequest) = error("no usado")
            override suspend fun elevation(route: Route) = Result.failure<ElevationProfile>(RuntimeException("boom"))
            override suspend fun attributes(route: Route) = Result.failure<RouteAttributes>(RuntimeException("boom"))
            override suspend fun elevationFor(geometry: List<com.nothingmaps.core.model.LatLng>) =
                Result.failure<ElevationProfile>(RuntimeException("boom"))
        }
        val useCase = EnrichRouteUseCase(failingRepo)

        val result = useCase(route(TravelMode.PIE))

        assertEquals(null, result.elevation)
        assertEquals(null, result.attributes)
    }
}
