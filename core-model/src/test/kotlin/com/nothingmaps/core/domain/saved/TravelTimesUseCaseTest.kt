package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.TravelMode
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

private class FakeRoutingRepository(
    private val delayMs: Long = 0,
    private val failing: Set<String> = emptySet(),   // ids de destino sin ruta
) : RoutingRepository {
    val requests = mutableListOf<RouteRequest>()
    var callCount = 0
        private set
    val active = AtomicInteger(0)
    val maxActive = AtomicInteger(0)

    override suspend fun routes(request: RouteRequest): Result<List<Route>> {
        callCount++
        requests += request
        val cur = active.incrementAndGet()
        maxActive.updateAndGet { maxOf(it, cur) }
        if (delayMs > 0) delay(delayMs)
        active.decrementAndGet()
        val destId = request.destination.placeId
        return if (destId in failing) {
            Result.failure(RoutingException(RoutingError.SinRuta))
        } else {
            Result.success(listOf(fakeRoute(request)))
        }
    }

    override suspend fun elevation(route: Route) = error("no se usa en este test")
    override suspend fun attributes(route: Route) = error("no se usa en este test")
    override suspend fun elevationFor(geometry: List<LatLng>) = error("no se usa en este test")
}

private fun fakeRoute(request: RouteRequest) = Route(
    id = "r-${request.destination.placeId}",
    mode = request.mode,
    origin = request.origin,
    destination = request.destination,
    geometry = listOf(request.origin.position, request.destination.position),
    lengthM = 500.0,
    durationS = 420.0,
    legs = emptyList(),
    maneuvers = emptyList(),
)

private val origin = LatLng(37.1524, -1.8945)

private fun place(id: String, position: LatLng, preferredMode: TravelMode? = null) = SavedPlace(
    place = Place(id = id, name = id, position = position, kind = PlaceKind.POI),
    listIds = setOf(1L),
    special = null,
    preferredMode = preferredMode,
    savedAtMs = 0L,
)

class TravelTimesUseCaseTest {

    @Test
    fun modo_a_pie_si_la_distancia_recta_es_menor_de_2_km() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = TravelTimesUseCase(repo) { 0L }
        val cerca = place("osm:cerca", LatLng(37.1600, -1.8945))   // ~840 m

        useCase.times(origin, listOf(cerca)).toList()

        assertEquals(TravelMode.PIE, repo.requests.single().mode)
    }

    @Test
    fun modo_coche_si_la_distancia_recta_es_2_km_o_mas() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = TravelTimesUseCase(repo) { 0L }
        val lejos = place("osm:lejos", LatLng(37.20, -1.8945))   // ~5.3 km

        useCase.times(origin, listOf(lejos)).toList()

        assertEquals(TravelMode.COCHE, repo.requests.single().mode)
    }

    @Test
    fun respeta_el_modo_preferido_aunque_este_cerca() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = TravelTimesUseCase(repo) { 0L }
        val cerca = place("osm:cerca", LatLng(37.1600, -1.8945), preferredMode = TravelMode.BICI)

        useCase.times(origin, listOf(cerca)).toList()

        assertEquals(TravelMode.BICI, repo.requests.single().mode)
    }

    @Test
    fun maximo_2_peticiones_a_la_vez() = runTest {
        val repo = FakeRoutingRepository(delayMs = 100)
        val useCase = TravelTimesUseCase(repo) { 0L }
        val places = (1..5).map { place("osm:p$it", LatLng(37.15 + it * 0.01, -1.8945)) }

        useCase.times(origin, places).toList()

        assertEquals(5, repo.callCount)
        assertTrue(repo.maxActive.get() <= 2, "maxActive fue ${repo.maxActive.get()}")
        assertEquals(2, repo.maxActive.get())
    }

    @Test
    fun sin_ruta_el_lugar_no_sale_en_el_mapa_final() = runTest {
        val repo = FakeRoutingRepository(failing = setOf("osm:sinruta"))
        val useCase = TravelTimesUseCase(repo) { 0L }
        val ok = place("osm:ok", LatLng(37.1600, -1.8945))
        val sinRuta = place("osm:sinruta", LatLng(37.1601, -1.8945))

        val last = useCase.times(origin, listOf(ok, sinRuta)).toList().last()

        assertTrue(last.containsKey("osm:ok"))
        assertFalse(last.containsKey("osm:sinruta"))
    }

    @Test
    fun cachea_5_minutos_por_lugar_modo_y_origen_a_100_m() = runTest {
        val repo = FakeRoutingRepository()
        var now = 0L
        val useCase = TravelTimesUseCase(repo) { now }
        val cerca = place("osm:cerca", LatLng(37.1600, -1.8945))

        useCase.times(origin, listOf(cerca)).toList()
        assertEquals(1, repo.callCount)

        now += 4 * 60 * 1_000L   // dentro de los 5 min: no repite la petición
        useCase.times(origin, listOf(cerca)).toList()
        assertEquals(1, repo.callCount)

        now += 2 * 60 * 1_000L   // ya pasaron los 5 min: vuelve a pedir
        useCase.times(origin, listOf(cerca)).toList()
        assertEquals(2, repo.callCount)
    }

    @Test
    fun un_origen_distinto_no_usa_la_cache_de_otro() = runTest {
        val repo = FakeRoutingRepository()
        val useCase = TravelTimesUseCase(repo) { 0L }
        val cerca = place("osm:cerca", LatLng(37.1600, -1.8945))

        useCase.times(origin, listOf(cerca)).toList()
        useCase.times(LatLng(origin.lat + 0.05, origin.lon), listOf(cerca)).toList()

        assertEquals(2, repo.callCount)
    }
}
