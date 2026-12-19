package com.nothingmaps.feature.auto.preview

import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RouteSelection
import com.nothingmaps.core.model.RouteSelectionStore
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.feature.auto.common.CarError
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

private class FakeLocation(private val fix: LocationFix?) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = emptyFlow()
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = fix
    override fun hasPermission(): Boolean = true
}

private class FakePreferences : AppPreferences {
    override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
    override val units: Flow<Units> = flowOf(Units.KM)
    override val houseNumbers: Flow<Boolean> = flowOf(false)
    override val openPlaceSheet: Flow<Boolean> = flowOf(true)
    override suspend fun setOpenPlaceSheet(enabled: Boolean) = Unit
    override fun fontPath(role: FontRole): Flow<String?> = flowOf(null)
    override suspend fun setFontPath(role: FontRole, path: String?) = Unit
}

private class FakeRoutingRepository(var result: Result<List<Route>> = Result.success(emptyList())) : RoutingRepository {
    val requests = mutableListOf<RouteRequest>()
    override suspend fun routes(request: RouteRequest): Result<List<Route>> {
        requests += request
        return result
    }
    override suspend fun elevation(route: Route) = error("no se usa")
    override suspend fun attributes(route: Route) = error("no se usa")
    override suspend fun elevationFor(geometry: List<LatLng>) = error("no se usa")
}

private class FakeRouteSelectionStore : RouteSelectionStore {
    private val _selection = MutableStateFlow<RouteSelection?>(null)
    override val selection = _selection
    override fun set(selection: RouteSelection) { _selection.value = selection }
}

private class FakeSession : NavigationSessionController {
    private val _isActive = MutableStateFlow(false)
    override val isActive = _isActive
    var started: Route? = null
    override fun start(route: Route) { started = route; _isActive.value = true }
    override fun stop() { _isActive.value = false }
}

private fun route(id: String, lengthM: Double = 1_000.0, durationS: Double = 600.0, street: String? = "A-7") = Route(
    id = id,
    mode = TravelMode.COCHE,
    origin = Waypoint(LatLng(37.0, -1.8), "", isCurrentLocation = true),
    destination = Waypoint(LatLng(37.2, -1.9), "Nira"),
    geometry = listOf(LatLng(37.0, -1.8), LatLng(37.2, -1.9)),
    lengthM = lengthM,
    durationS = durationS,
    legs = emptyList(),
    maneuvers = emptyList(),
    summaryName = street?.let { "por $it" },
)

/** plan-auto.md §2.5/§5.2/§5.3 «Vista previa»: intercambio de alternativa, «Iniciar», errores. JVM puro. */
class CarRoutePreviewPresenterTest {

    private fun destination() = Waypoint(LatLng(37.2, -1.9), "Nira")

    @Test
    fun sin_fix_no_calcula_y_marca_sin_conexion() = runTest {
        val routing = FakeRoutingRepository()
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(null), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this,
        )
        advanceUntilIdle()
        assertEquals(CarError.SIN_CONEXION, presenter.state.value.error)
        assertTrue(routing.requests.isEmpty())
    }

    @Test
    fun dos_rutas_la_primera_es_la_principal() = runTest {
        val routing = FakeRoutingRepository(Result.success(listOf(route("principal"), route("alt", street = "N-340"))))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this, clock = { 0L }, zone = ZoneOffset.UTC,
        )
        advanceUntilIdle()
        val st = presenter.state.value
        assertEquals(0, st.selected)
        assertEquals(2, st.options.size)
        assertEquals("principal", st.options[0].routeId)
        assertEquals("por A-7", st.options[0].viaText)
    }

    @Test
    fun elegir_la_alternativa_intercambia_la_seleccion() = runTest {
        val routing = FakeRoutingRepository(Result.success(listOf(route("principal"), route("alt"))))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this,
        )
        advanceUntilIdle()
        presenter.onEvent(CarRoutePreviewEvent.Selected(1))
        assertEquals(1, presenter.state.value.selected)
    }

    @Test
    fun seleccionar_por_id_desde_el_mapa_hace_lo_mismo_que_la_fila() = runTest {
        val routing = FakeRoutingRepository(Result.success(listOf(route("principal"), route("alt"))))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this,
        )
        advanceUntilIdle()
        presenter.selectById("alt")
        assertEquals(1, presenter.state.value.selected)
    }

    @Test
    fun iniciar_guarda_la_seleccion_y_arranca_la_sesion() = runTest {
        val routing = FakeRoutingRepository(Result.success(listOf(route("principal"), route("alt"))))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val selectionStore = FakeRouteSelectionStore()
        val session = FakeSession()
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            selectionStore, session, this,
        )
        advanceUntilIdle()
        presenter.onEvent(CarRoutePreviewEvent.Selected(1))
        presenter.onEvent(CarRoutePreviewEvent.Start)
        assertEquals("alt", session.started?.id)
        assertEquals("alt", selectionStore.selection.value?.route?.id)
        assertEquals(listOf("principal"), selectionStore.selection.value?.alternatives?.map { it.id })
        assertEquals(CarRoutePreviewEffect.Started, presenter.effects.first())
    }

    @Test
    fun cero_rutas_es_sin_resultados() = runTest {
        val routing = FakeRoutingRepository(Result.success(emptyList()))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this,
        )
        advanceUntilIdle()
        assertEquals(CarError.SIN_RESULTADOS, presenter.state.value.error)
        assertFalse(presenter.state.value.loading)
    }

    @Test
    fun fallo_de_red_es_sin_conexion_y_reintentar_vuelve_a_pedir() = runTest {
        val routing = FakeRoutingRepository(Result.failure(RuntimeException("sin red")))
        val fix = LocationFix(LatLng(37.0, -1.8), 5f, 10f, 0f, 0L)
        val presenter = CarRoutePreviewPresenter(
            destination(), "Nira", routing, FakeLocation(fix), FakePreferences(),
            FakeRouteSelectionStore(), FakeSession(), this,
        )
        advanceUntilIdle()
        assertEquals(CarError.SIN_CONEXION, presenter.state.value.error)
        routing.result = Result.success(listOf(route("principal")))
        presenter.onEvent(CarRoutePreviewEvent.Retry)
        advanceUntilIdle()
        assertEquals(null, presenter.state.value.error)
        assertEquals(1, presenter.state.value.options.size)
    }
}
