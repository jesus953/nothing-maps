package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.Waypoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

private class FakeRoutingRepository(private val failingModes: Set<TravelMode> = emptySet()) : RoutingRepository {
    val requests = mutableListOf<RouteRequest>()

    override suspend fun routes(request: RouteRequest): Result<List<Route>> {
        requests += request
        return if (request.mode in failingModes) {
            Result.failure(RoutingException(RoutingError.SinRuta))
        } else {
            Result.success(listOf(fakeRoute(request)))
        }
    }

    override suspend fun elevation(route: Route) = Result.success(com.nothingmaps.core.model.ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0))
    override suspend fun attributes(route: Route) = Result.success(RouteAttributes(emptyList()))
    override suspend fun elevationFor(geometry: List<com.nothingmaps.core.model.LatLng>) =
        Result.success(com.nothingmaps.core.model.ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0))

    private fun fakeRoute(request: RouteRequest) = Route(
        id = "fake-${request.mode}",
        mode = request.mode,
        origin = request.origin,
        destination = request.destination,
        geometry = listOf(request.origin.position, request.destination.position),
        lengthM = 1_000.0,
        durationS = 600.0,
        legs = listOf(Leg(1_000.0, 600.0, 0..0)),
        maneuvers = emptyList(),
    )
}

private class FakeAppPreferences : AppPreferences {
    override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
    override val units: Flow<Units> = flowOf(Units.KM)
    override val houseNumbers: Flow<Boolean> = flowOf(true)
    override val openPlaceSheet: Flow<Boolean> = flowOf(true)
    override suspend fun setOpenPlaceSheet(enabled: Boolean) {}
    override fun fontPath(role: FontRole): Flow<String?> = flowOf(null)
    override suspend fun setFontPath(role: FontRole, path: String?) {}
}

class CalculateRoutesUseCaseTest {

    private val origin = Waypoint(LatLng(37.1524, -1.8945), "Olmar")
    private val destination = Waypoint(LatLng(37.2436, -1.8591), "Nira")

    @Test
    fun se_emite_por_modo_y_el_estado_final_tiene_los_tres_modos_listos() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = CalculateRoutesUseCase(repo, FakeAppPreferences())

        val emissions = useCase(origin, destination).toList()

        assertTrue(emissions.size > 1, "deberia emitir mas de una vez (inicial + por cada modo)")
        val final = emissions.last()
        TravelMode.entries.forEach { mode ->
            assertEquals(ModeStatus.Lista, final.getValue(mode).status)
        }
    }

    @Test
    fun un_modo_falla_y_los_otros_llegan() = runTest {
        val repo = FakeRoutingRepository(failingModes = setOf(TravelMode.PIE))
        val useCase = CalculateRoutesUseCase(repo, FakeAppPreferences())

        val final = useCase(origin, destination).toList().last()

        assertEquals(ModeStatus.Lista, final.getValue(TravelMode.COCHE).status)
        assertEquals(ModeStatus.Lista, final.getValue(TravelMode.BICI).status)
        val pieStatus = final.getValue(TravelMode.PIE).status
        assertTrue(pieStatus is ModeStatus.Error)
        assertEquals(RoutingError.SinRuta, (pieStatus as ModeStatus.Error).error)
    }

    @Test
    fun coche_pide_una_alternativa_y_los_demas_modos_no() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = CalculateRoutesUseCase(repo, FakeAppPreferences())

        useCase(origin, destination).toList()

        val cocheRequest = repo.requests.first { it.mode == TravelMode.COCHE }
        assertEquals(1, cocheRequest.alternates)
        val pieRequest = repo.requests.first { it.mode == TravelMode.PIE }
        assertEquals(0, pieRequest.alternates)
        val biciRequest = repo.requests.first { it.mode == TravelMode.BICI }
        assertEquals(0, biciRequest.alternates)
    }
}
