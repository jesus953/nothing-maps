package com.nothingmaps.feature.place

import app.cash.turbine.test
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.domain.transit.TransitSource
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.feature.place.TransitFixtures.bus77A
import com.nothingmaps.feature.place.TransitFixtures.departure
import com.nothingmaps.feature.place.TransitFixtures.now
import com.nothingmaps.feature.place.TransitFixtures.rennweg
import com.nothingmaps.feature.place.TransitFixtures.tram71
import com.nothingmaps.feature.place.TransitFixtures.tramO
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Sección de transporte de [PlaceSheetViewModel]: solo se pregunta por las paradas, al abrir la ficha y con
 * «Actualizar»; carga/vacío/error; y la cuenta atrás corre sin red. Mismos fakes que [PlaceSheetViewModelTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceSheetTransitViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val rennwegTram = Place(
        id = "osm:N2001",
        name = "Rennweg",
        position = rennweg,
        kind = PlaceKind.POI,
        category = PoiCategory.TRANVIA,
        categoryLabel = "Tranvía",
    )
    private val cafe = Place(
        id = "osm:N100",
        name = "Café Plaza",
        position = LatLng(48.1957, 16.3840),
        kind = PlaceKind.POI,
        category = PoiCategory.CAFE,
    )

    private var clock = now

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(place: Place, transit: FakeTransit) = PlaceSheetViewModel(
        placeCache = InMemoryPlaceCache().apply { put(place) },
        savedPlaces = PlaceSheetViewModelTest.FakeSaved(emptyList()),
        locationProvider = PlaceSheetViewModelTest.FakeLocation(null),
        resolvePlaceName = ResolvePlaceNameUseCase(PlaceSheetViewModelTest.FakeGeocoder()),
        placeDetails = PlaceSheetViewModelTest.FakeDetails(),
        transit = transit,
    ).apply { clockMs = { clock } }

    private fun withData() = FakeTransit(
        lines = Result.success(listOf(tramO, tram71, bus77A)),
        departures = Result.success(listOf(departure(tramO, 2, headsign = "Praterstern"), departure(tram71, 5, headsign = "Börse"))),
    )

    @Test
    fun un_lugar_que_no_es_parada_no_pide_nada_de_transporte() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(cafe, transit)
        vm.load(cafe.id)
        vm.onEvent(PlaceSheetEvent.TransitRefresh)
        vm.onEvent(PlaceSheetEvent.TransitTick)

        assertEquals(0, transit.calls)
        assertNull(vm.state.value.transit)
    }

    @Test
    fun un_lugar_sin_categoria_tampoco() = runTest(dispatcher) {
        val transit = withData()
        val sinCategoria = cafe.copy(id = "geo:48.19559,16.38342", category = null, kind = PlaceKind.PUNTO_MARCADO)
        val vm = viewModel(sinCategoria, transit)
        vm.load(sinCategoria.id)

        assertEquals(0, transit.calls)
        assertNull(vm.state.value.transit)
    }

    @Test
    fun una_parada_pide_lineas_y_salidas_al_abrir_con_su_posicion_nombre_y_tipo() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        assertEquals(1, transit.linesCalls)
        assertEquals(1, transit.departuresCalls)
        assertEquals(0, transit.planCalls)
        assertEquals(StopTransitMapper.REQUESTED_DEPARTURES, transit.lastLimit)
        val query = assertNotNull(transit.lastQuery)
        assertEquals(rennweg, query.position)
        assertEquals("Rennweg", query.name)
        assertEquals(PoiCategory.TRANVIA, query.category)

        val ui = assertNotNull(vm.state.value.transit)
        assertFalse(ui.loading)
        assertEquals(listOf(TransitMode.TRANVIA, TransitMode.BUS), ui.lineGroups.map { it.mode })
        assertEquals(listOf("en 2 min", "en 5 min"), ui.departures.map { it.departsIn })
    }

    @Test
    fun las_paradas_de_autobus_tambien_son_de_transporte() = runTest(dispatcher) {
        val transit = withData()
        val busStop = rennwegTram.copy(id = "osm:N2002", category = PoiCategory.BUS)
        val vm = viewModel(busStop, transit)
        vm.load(busStop.id)

        assertEquals(1, transit.departuresCalls)
        assertEquals(TransitMode.BUS, vm.state.value.transit?.lineGroups?.first()?.mode)
    }

    @Test
    fun mientras_carga_hay_esqueleto_y_luego_los_datos() = runTest(dispatcher) {
        val transit = withData().apply { gate = CompletableDeferred() }
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        assertEquals(true, vm.state.value.transit?.loading)
        assertEquals("Rennweg", vm.state.value.title) // el resto de la ficha no espera al transporte

        transit.gate?.complete(Unit)
        val ui = assertNotNull(vm.state.value.transit)
        assertFalse(ui.loading)
        assertEquals(2, ui.departures.size)
    }

    @Test
    fun sin_lineas_ni_salidas_no_se_pinta_la_seccion() = runTest(dispatcher) {
        val transit = FakeTransit()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        assertEquals(1, transit.departuresCalls)
        assertNull(vm.state.value.transit)
    }

    @Test
    fun sin_red_sale_reintentar_y_reintentar_vuelve_a_pedir_todo() = runTest(dispatcher) {
        val transit = FakeTransit(
            lines = Result.failure(IOException("sin red")),
            departures = Result.failure(IOException("sin red")),
        )
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        val error = assertNotNull(vm.state.value.transit)
        assertTrue(error.error)
        assertTrue(error.departures.isEmpty())
        assertEquals("Rennweg", vm.state.value.title) // el error no tapa la ficha

        transit.lines = withData().lines
        transit.departures = withData().departures
        vm.onEvent(PlaceSheetEvent.TransitRefresh)

        assertEquals(2, transit.linesCalls) // las líneas no llegaron: se vuelven a pedir
        assertEquals(2, transit.departuresCalls)
        val ok = assertNotNull(vm.state.value.transit)
        assertFalse(ok.error)
        assertEquals(2, ok.lineGroups.size)
        assertEquals(2, ok.departures.size)
    }

    @Test
    fun una_excepcion_del_repositorio_cuenta_como_sin_red() = runTest(dispatcher) {
        val transit = object : com.nothingmaps.core.model.TransitRepository by FakeTransit() {
            override suspend fun departures(stop: com.nothingmaps.core.model.TransitStopQuery, limit: Int) =
                throw IOException("timeout")
        }
        val vm = PlaceSheetViewModel(
            placeCache = InMemoryPlaceCache().apply { put(rennwegTram) },
            savedPlaces = PlaceSheetViewModelTest.FakeSaved(emptyList()),
            locationProvider = PlaceSheetViewModelTest.FakeLocation(null),
            resolvePlaceName = ResolvePlaceNameUseCase(PlaceSheetViewModelTest.FakeGeocoder()),
            placeDetails = PlaceSheetViewModelTest.FakeDetails(),
            transit = transit,
        )
        vm.load(rennwegTram.id)

        assertEquals(true, vm.state.value.transit?.error)
    }

    @Test
    fun actualizar_pide_solo_las_salidas_si_las_lineas_ya_llegaron() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        transit.departures = Result.success(listOf(departure(bus77A, 1, headsign = "Hauptbahnhof")))
        vm.onEvent(PlaceSheetEvent.TransitRefresh)

        assertEquals(1, transit.linesCalls)
        assertEquals(2, transit.departuresCalls)
        assertEquals(listOf("77A"), vm.state.value.transit?.departures?.map { it.line.name })
    }

    @Test
    fun actualizar_con_una_peticion_en_vuelo_no_pide_otra_y_lo_cargado_sigue_a_la_vista() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        transit.gate = CompletableDeferred()
        vm.onEvent(PlaceSheetEvent.TransitRefresh)
        vm.onEvent(PlaceSheetEvent.TransitRefresh)
        val refreshing = assertNotNull(vm.state.value.transit)
        assertTrue(refreshing.refreshing)
        assertEquals(2, refreshing.departures.size)
        assertEquals(2, transit.departuresCalls)

        transit.gate?.complete(Unit)
        assertEquals(false, vm.state.value.transit?.refreshing)
    }

    @Test
    fun actualizar_sin_red_conserva_lo_que_habia_y_avisa() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)

        transit.departures = Result.failure(IOException("sin red"))
        vm.onEvent(PlaceSheetEvent.TransitRefresh)

        val ui = assertNotNull(vm.state.value.transit)
        assertTrue(ui.error)
        assertEquals(2, ui.departures.size)
    }

    @Test
    fun la_cuenta_atras_cambia_sin_pedir_nada_a_la_red() = runTest(dispatcher) {
        val transit = withData()
        val vm = viewModel(rennwegTram, transit)
        vm.load(rennwegTram.id)
        val callsBefore = transit.calls
        assertEquals("en 5 min", vm.state.value.transit?.departures?.last()?.departsIn)

        clock = now + 2 * 60_000L
        vm.onEvent(PlaceSheetEvent.TransitTick)
        assertEquals(listOf("ahora", "en 3 min"), vm.state.value.transit?.departures?.map { it.departsIn })

        clock = now + 4 * 60_000L
        vm.onEvent(PlaceSheetEvent.TransitTick)
        assertEquals(listOf("en 1 min"), vm.state.value.transit?.departures?.map { it.departsIn })

        assertEquals(callsBefore, transit.calls)
    }

    @Test
    fun mas_n_y_ver_mas_despliegan_sin_red() = runTest(dispatcher) {
        val trains = (1..12).map { TransitLine("S$it", TransitMode.TREN) }
        val transit = FakeTransit(
            lines = Result.success(trains),
            departures = Result.success((0 until 12).map { departure(tram71, it * 3) }),
        )
        val station = rennwegTram.copy(id = "osm:N2003", category = PoiCategory.TREN)
        val vm = viewModel(station, transit)
        vm.load(station.id)
        val callsBefore = transit.calls

        assertEquals(4, vm.state.value.transit?.lineGroups?.single()?.hidden)
        assertEquals(6, vm.state.value.transit?.departures?.size)

        vm.onEvent(PlaceSheetEvent.TransitShowAllLines)
        vm.onEvent(PlaceSheetEvent.TransitToggleDepartures)
        assertEquals(12, vm.state.value.transit?.lineGroups?.single()?.lines?.size)
        assertEquals(12, vm.state.value.transit?.departures?.size)

        vm.onEvent(PlaceSheetEvent.TransitToggleDepartures)
        assertEquals(6, vm.state.value.transit?.departures?.size)
        assertEquals(callsBefore, transit.calls)
    }

    @Test
    fun la_fuente_abre_la_pagina_de_transitous() = runTest(dispatcher) {
        val vm = viewModel(rennwegTram, withData())
        vm.load(rennwegTram.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.TransitSourceClicked)
            assertEquals(PlaceSheetEffect.OpenUrl(TransitSource.URL), awaitItem())
        }
    }
}
