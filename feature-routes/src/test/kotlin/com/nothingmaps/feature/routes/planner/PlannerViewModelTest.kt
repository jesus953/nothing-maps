package com.nothingmaps.feature.routes.planner

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.nothingmaps.core.domain.routes.CalculateRoutesUseCase
import com.nothingmaps.core.domain.routes.EnrichRouteUseCase
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.routes.InMemoryRouteSelectionStore
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.model.TransitPlan
import com.nothingmaps.core.ui.model.TransitStatus
import com.nothingmaps.feature.routes.R
import com.nothingmaps.feature.routes.planner.transit.FakeTransitRepository
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakeLocationProvider(var lastKnownFix: LocationFix? = null) : LocationProvider {
    val fixesFlow = MutableSharedFlow<LocationFix>(replay = 0, extraBufferCapacity = 1)
    override fun fixes(intervalMs: Long): Flow<LocationFix> = fixesFlow
    override fun compassHeading(): Flow<Float> = flowOf(0f)
    override suspend fun lastKnown(): LocationFix? = lastKnownFix
    override fun hasPermission(): Boolean = true
}

private class FakeRoutingRepository(private val failAll: Boolean = false) : RoutingRepository {
    val requests = mutableListOf<RouteRequest>()

    override suspend fun routes(request: RouteRequest): Result<List<Route>> {
        requests += request
        return if (failAll) {
            Result.failure(RoutingException(RoutingError.Servidor(500)))
        } else {
            Result.success(listOf(fakeRoute(request)))
        }
    }

    override suspend fun elevation(route: Route) = Result.success(ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0))
    override suspend fun attributes(route: Route) = Result.success(RouteAttributes(emptyList()))
    override suspend fun elevationFor(geometry: List<LatLng>) = Result.success(ElevationProfile(emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0))

    private fun fakeRoute(request: RouteRequest) = Route(
        id = "fake-${request.mode}-${requests.size}",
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

private class FakeNavigationSessionController : NavigationSessionController {
    private val _isActive = MutableStateFlow(false)
    override val isActive: StateFlow<Boolean> = _isActive
    override fun start(route: Route) { _isActive.value = true }
    override fun stop() { _isActive.value = false }
}

private suspend fun ReceiveTurbine<PlannerUiState>.awaitUntil(predicate: (PlannerUiState) -> Boolean): PlannerUiState {
    var item = awaitItem()
    while (!predicate(item)) item = awaitItem()
    return item
}

/**
 * Tests de los arreglos del revisor (T7.1) sobre `PlannerViewModel`: 1) `PlacePicked` va al campo
 * que se abrió, no al que adivina el estado; 2) nunca se calcula desde `LatLng(0,0)`; 4) error
 * visible + `Retry`, y destino inicial resuelto por `placeCache` cuando faltan las coordenadas.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34]) // sdk 35 dispara ApplicationSharedMemory.create, roto en este JDK (mismo ajuste que :core-ui)
class PlannerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val olmar = LatLng(37.1524, -1.8945)
    private val fixOlmar = LocationFix(olmar, 5f, null, null, 0L)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun handle(vararg pairs: Pair<String, Any?>): SavedStateHandle = SavedStateHandle(pairs.toMap())

    private fun viewModel(
        savedStateHandle: SavedStateHandle,
        locationProvider: LocationProvider,
        routingRepository: RoutingRepository = FakeRoutingRepository(),
        placeCache: InMemoryPlaceCache = InMemoryPlaceCache(),
        savedPlaces: FakeSavedPlaces = FakeSavedPlaces(),
        userMarkers: FakeUserMarkers = FakeUserMarkers(),
        reverse: Place? = null,
        transit: FakeTransitRepository = FakeTransitRepository(),
    ) = PlannerViewModel(
        context = context,
        savedStateHandle = savedStateHandle,
        locationProvider = locationProvider,
        calculateRoutes = CalculateRoutesUseCase(routingRepository, FakeAppPreferences()),
        enrichRoute = EnrichRouteUseCase(routingRepository),
        placeCache = placeCache,
        routeSelectionStore = InMemoryRouteSelectionStore(),
        navigationSessionController = FakeNavigationSessionController(),
        savedPlaces = savedPlaces,
        userMarkers = userMarkers,
        resolvePlaceName = resolvePlaceName(reverse),
        transitRepository = transit,
    )

    // ---- G.9: estrella del destino, marcadores y guardados en el mapa, destino desde un marcador ----

    @Test
    fun destinationSaved_es_null_sin_destino_y_con_destino_igual_a_mi_ubicacion() = runTest(testDispatcher) {
        val sinDestino = viewModel(handle(), FakeLocationProvider(fixOlmar))
        assertNull(sinDestino.state.value.destinationSaved)

        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira", "destPlaceId" to "osm:R1"),
            locationProvider = FakeLocationProvider(fixOlmar),
        )
        assertEquals(false, vm.state.value.destinationSaved)

        // Invertir: el destino pasa a ser «Tu ubicación» → no se puede guardar, y la estrella no hace nada.
        vm.onEvent(PlannerEvent.Swap)
        assertNull(vm.state.value.destinationSaved)
        vm.onEvent(PlannerEvent.SaveDestinationClicked)
        assertNull(vm.state.value.toast)
    }

    @Test
    fun la_estrella_alterna_favoritos_y_avisa() = runTest(testDispatcher) {
        val saved = FakeSavedPlaces()
        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira", "destPlaceId" to "osm:R1"),
            locationProvider = FakeLocationProvider(fixOlmar),
            savedPlaces = saved,
        )
        assertEquals(false, vm.state.value.destinationSaved)

        vm.onEvent(PlannerEvent.SaveDestinationClicked)
        assertEquals(true, vm.state.value.destinationSaved)
        assertEquals(listOf("osm:R1"), saved.all.value.map { it.place.id })
        assertEquals("Nira", saved.all.value.single().place.name)
        val toast = vm.state.value.toast
        assertEquals(PlannerToastAction.CAMBIAR, toast?.action)
        assertEquals("Guardado en Favoritos", toast?.ui?.message)
        assertEquals("CAMBIAR", toast?.ui?.actionLabel)

        // «CAMBIAR» abre la hoja «Guardar en» con Favoritos marcado.
        vm.onEvent(PlannerEvent.ToastActionClicked)
        assertEquals(setOf(1L), vm.state.value.saveTargets?.checked)
        vm.onEvent(PlannerEvent.SaveSheetDismissed)
        assertNull(vm.state.value.saveTargets)

        // Segundo toque: se quita y avisa con DESHACER; el aviso se va solo a los 4 s.
        vm.onEvent(PlannerEvent.SaveDestinationClicked)
        assertEquals(false, vm.state.value.destinationSaved)
        assertEquals(PlannerToastAction.DESHACER, vm.state.value.toast?.action)
        advanceTimeBy(4_100)
        assertNull(vm.state.value.toast)
    }

    @Test
    fun marcadores_y_guardados_se_pintan_en_el_mapa_del_planificador() = runTest(testDispatcher) {
        val marker = UserMarker("m1", LatLng(37.15, -1.89), MarkerIcon.CORAZON, "Casa de Juan", null, 0, 0)
        val casa = SavedPlace(Place("osm:N1", "Casa", LatLng(37.16, -1.88), PlaceKind.DIRECCION), emptySet(), SpecialPlace.CASA, null, 0)
        val fav = SavedPlace(Place("osm:N2", "Café Plaza", LatLng(37.17, -1.87), PlaceKind.POI), setOf(1L), null, null, 0)
        val vm = viewModel(
            savedStateHandle = handle(),
            locationProvider = FakeLocationProvider(fixOlmar),
            savedPlaces = FakeSavedPlaces(listOf(casa, fav)),
            userMarkers = FakeUserMarkers(listOf(marker)),
        )

        val s = vm.state.value
        assertEquals(listOf(UserMarkerPin("m1", marker.position, "corazon", "Casa de Juan")), s.userMarkers)
        assertEquals(
            listOf(
                SavedPin("osm:N1", casa.place.position, "Casa", SavedPinKind.CASA),
                SavedPin("osm:N2", fav.place.position, "Café Plaza", SavedPinKind.FAVORITO),
            ),
            s.savedPins,
        )

        // Tocar un marcador en el mapa lo pone de destino.
        vm.onEvent(PlannerEvent.UserMarkerTapped("m1"))
        assertEquals("Casa de Juan", vm.state.value.destination?.name)
        assertEquals("mk:m1", vm.state.value.destination?.placeId)
    }

    @Test
    fun destino_desde_un_marcador_sin_nombre_usa_el_nombre_legible() = runTest(testDispatcher) {
        val punto = LatLng(37.15240, -1.89450)
        val marker = UserMarker("m2", punto, MarkerIcon.PUNTO, null, null, 0, 0)
        val fuente = Place("osm:N9", "Fuente morisca de Olmar", LatLng(37.15250, -1.89450), PlaceKind.POI)
        val vm = viewModel(
            savedStateHandle = handle("destPlaceId" to "mk:m2", "destLat" to punto.lat, "destLon" to punto.lon, "destName" to "Punto marcado"),
            locationProvider = FakeLocationProvider(fixOlmar),
            userMarkers = FakeUserMarkers(listOf(marker)),
            reverse = fuente,
        )

        vm.state.test {
            val named = awaitUntil { it.destination?.name == "Fuente morisca de Olmar" }
            assertEquals("mk:m2", named.destination?.placeId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun destino_desde_un_marcador_con_solo_el_id_toma_su_punto_y_su_nombre() = runTest(testDispatcher) {
        val marker = UserMarker("m3", LatLng(37.14, -1.85), MarkerIcon.BANDERIN, "Mirador del cerro", null, 0, 0)
        val vm = viewModel(
            savedStateHandle = handle("destPlaceId" to "mk:m3"),
            locationProvider = FakeLocationProvider(fixOlmar),
            userMarkers = FakeUserMarkers(listOf(marker)),
        )

        vm.state.test {
            val withDest = awaitUntil { it.destination != null }
            assertEquals("Mirador del cerro", withDest.destination?.name)
            assertEquals(marker.position, withDest.destination?.position)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // 1) BLOQUEANTE: con destino ya elegido, tocar destino y elegir otro lugar no debe tocar el origen;
    // y desde el FAB (OriginClicked), el lugar elegido debe ir al origen, no al destino.
    @Test
    fun placePicked_usa_el_campo_que_abrio_el_buscador() = runTest(testDispatcher) {
        val placeCache = InMemoryPlaceCache()
        placeCache.put(Place("montiba", "Montíba", LatLng(37.1399, -1.8512), PlaceKind.LOCALIDAD))
        placeCache.put(Place("miubicacion", "Mi calle", LatLng(37.1600, -1.9000), PlaceKind.DIRECCION))
        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira"),
            locationProvider = FakeLocationProvider(fixOlmar),
            placeCache = placeCache,
        )

        vm.state.test {
            val withOrigin = awaitUntil { it.destination?.name == "Nira" && it.origin != null }
            val originNameBefore = withOrigin.origin?.name

            // Destino ya elegido: tocar "destino" otra vez y elegir Montíba NO debe ir al origen.
            vm.onEvent(PlannerEvent.DestinationClicked)
            vm.onEvent(PlannerEvent.PlacePicked("montiba"))
            val afterDestinationPick = awaitUntil { it.destination?.name == "Montíba" }
            assertEquals(originNameBefore, afterDestinationPick.origin?.name)

            // Desde el FAB de origen: el lugar elegido va al origen, el destino no cambia.
            vm.onEvent(PlannerEvent.OriginClicked)
            vm.onEvent(PlannerEvent.PlacePicked("miubicacion"))
            val afterOriginPick = awaitUntil { it.origin?.name == "Mi calle" }
            assertEquals("Montíba", afterOriginPick.destination?.name)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // 2) BLOQUEANTE: sin última posición, se espera un fix real (nunca se calcula desde 0,0).
    @Test
    fun sin_ultima_posicion_espera_un_fix_y_nunca_usa_0_0() = runTest(testDispatcher) {
        val locationProvider = FakeLocationProvider(lastKnownFix = null)
        val repo = FakeRoutingRepository()
        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira"),
            locationProvider = locationProvider,
            routingRepository = repo,
        )

        vm.state.test {
            // Llega un fix real antes del límite de tiempo: se usa esa posición, no (0,0).
            locationProvider.fixesFlow.emit(fixOlmar)
            val resolved = awaitUntil { it.origin != null }
            assertEquals(olmar, resolved.origin?.position)
            assertTrue(repo.requests.all { it.origin.position == olmar })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sin_fix_en_el_limite_de_tiempo_avisa_y_no_calcula() = runTest(testDispatcher) {
        val locationProvider = FakeLocationProvider(lastKnownFix = null)
        val repo = FakeRoutingRepository()
        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira"),
            locationProvider = locationProvider,
            routingRepository = repo,
        )

        vm.state.test {
            advanceTimeBy(15_000) // pasa el límite de espera del fix sin que llegue ninguno
            val timedOut = awaitUntil { it.error != null }
            assertNull(timedOut.origin)
            assertEquals(context.getString(R.string.planner_location_unavailable), timedOut.error)
            assertTrue(repo.requests.isEmpty(), "nunca debe calcularse una ruta sin origen real")

            // Retry reintenta el fix (no el cálculo) mientras siga sin origen.
            locationProvider.lastKnownFix = fixOlmar
            vm.onEvent(PlannerEvent.Retry)
            val retried = awaitUntil { it.origin != null }
            assertEquals(olmar, retried.origin?.position)

            cancelAndIgnoreRemainingEvents()
        }
    }

    // 4) IMPORTANTE: error visible + Retry, y destino inicial resuelto por placeCache sin coordenadas.
    @Test
    fun sin_coordenadas_el_destino_se_busca_en_placeCache() = runTest(testDispatcher) {
        val placeCache = InMemoryPlaceCache()
        placeCache.put(Place("montiba", "Montíba", LatLng(37.1399, -1.8512), PlaceKind.LOCALIDAD))
        val vm = viewModel(
            savedStateHandle = handle("destPlaceId" to "montiba"), // sin destLat/destLon
            locationProvider = FakeLocationProvider(fixOlmar),
            placeCache = placeCache,
        )

        vm.state.test {
            // Con placeCache, el destino no se descarta ni queda en (lat, 0.0).
            val withDestination = awaitUntil { it.destination != null }
            assertEquals("Montíba", withDestination.destination?.name)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun error_de_calculo_se_pinta_y_retry_recalcula() = runTest(testDispatcher) {
        val repo = FakeRoutingRepository(failAll = true)
        val vm = viewModel(
            savedStateHandle = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira"),
            locationProvider = FakeLocationProvider(fixOlmar),
            routingRepository = repo,
        )

        vm.state.test {
            val failed = awaitUntil { it.error != null }
            assertEquals(context.getString(R.string.planner_no_route), failed.error)
            val requestsBeforeRetry = repo.requests.size

            vm.onEvent(PlannerEvent.Retry)
            awaitUntil { repo.requests.size > requestsBeforeRetry }
            assertTrue(repo.requests.size > requestsBeforeRetry, "Retry debe volver a pedir la ruta")

            cancelAndIgnoreRemainingEvents()
        }
    }
    // ---- Transporte público: la red solo con un toque (pestaña, «Más tarde», «Reintentar») ----

    private val nira = handle("destLat" to 37.2469, "destLon" to -1.8683, "destName" to "Nira")

    @Test
    fun transporte_no_se_pide_nada_hasta_tocar_la_pestana() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { Result.success(TransitPlan(listOf(TransitFixtures.urbana()))) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)

        // Con coche, a pie y bici no sale nada de transporte; la pestaña no enseña tiempo.
        vm.onEvent(PlannerEvent.ModeSelected(com.nothingmaps.core.model.TravelMode.PIE))
        vm.onEvent(PlannerEvent.ModeSelected(com.nothingmaps.core.model.TravelMode.BICI))
        assertTrue(transit.requests.isEmpty())
        assertNull(vm.state.value.transitTab.timeLabel)
        assertEquals(TransitStatus.IDLE, vm.state.value.transit.status)

        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(1, transit.requests.size)
        val request = transit.requests.single()
        assertEquals(olmar, request.from)
        assertEquals(LatLng(37.2469, -1.8683), request.to)
        assertNull(request.timeEpochMs) // «ahora»
        assertNull(request.cursor)

        // Volver a tocarla con el resultado ya en la mano no repite la petición.
        vm.onEvent(PlannerEvent.ModeSelected(com.nothingmaps.core.model.TravelMode.COCHE))
        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(1, transit.requests.size)
    }

    @Test
    fun transporte_cargando_y_luego_la_lista_con_el_mapa() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Result<TransitPlan>>()
        val transit = FakeTransitRepository { gate.await() }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)

        vm.onEvent(PlannerEvent.TransitSelected)
        val loading = vm.state.value
        assertTrue(loading.transitSelected)
        assertEquals(TransitStatus.LOADING, loading.transit.status)
        assertNull(loading.transitTab.timeLabel)
        assertTrue(loading.routesOnMap.isEmpty(), "con la pestaña de transporte no se pinta la ruta en coche")
        assertEquals(false, loading.canStart)

        val larga = TransitFixtures.vienaBratislava()
        val urbana = TransitFixtures.urbana()
        gate.complete(Result.success(TransitPlan(listOf(larga, urbana), laterCursor = "c1")))
        val ready = vm.state.value
        assertEquals(TransitStatus.READY, ready.transit.status)
        assertEquals(2, ready.transit.options.size)
        assertEquals("12 min", ready.transitTab.timeLabel) // la más rápida
        assertEquals(ready.transit.options[1].id, ready.transit.highlightedId)
        assertTrue(ready.transit.canLoadLater)
        // En el mapa, la más rápida: a pie, U6 con su color, a pie.
        assertEquals(listOf(null, 0xFF9D6830.toInt(), null), ready.routesOnMap.map { it.lineColorArgb })
        assertTrue(ready.mapFitKey != null)
        assertEquals(false, ready.canStart, "en transporte no hay «Iniciar»")

        // Al tocar una opción se abre su detalle y el mapa la enseña; al volver, la lista.
        vm.onEvent(PlannerEvent.TransitOptionClicked(ready.transit.options[0].id))
        val detail = vm.state.value
        assertEquals("1 h 27 min", detail.transit.detail?.option?.durationLabel)
        assertEquals(TransitFixtures.vienaBratislava().legs.size, detail.routesOnMap.size)
        assertTrue(detail.mapFitKey != ready.mapFitKey)
        vm.onEvent(PlannerEvent.TransitDetailClosed)
        assertNull(vm.state.value.transit.detail)

        // Iniciar y Pasos no hacen nada en transporte.
        vm.onEvent(PlannerEvent.StartClicked)
        vm.onEvent(PlannerEvent.StepsClicked)
        assertTrue(vm.state.value.transitSelected)

        // De vuelta a coche: la ruta en coche, sin nada de transporte en el mapa.
        vm.onEvent(PlannerEvent.ModeSelected(com.nothingmaps.core.model.TravelMode.COCHE))
        assertTrue(vm.state.value.routesOnMap.all { it.lineColorArgb == null })
        assertNull(vm.state.value.mapFitKey)
        assertEquals("12 min", vm.state.value.transitTab.timeLabel, "la pestaña conserva su tiempo")
    }

    @Test
    fun transporte_sin_conexion_y_reintentar() = runTest(testDispatcher) {
        var fail = true
        val transit = FakeTransitRepository {
            if (fail) Result.failure(java.io.IOException("sin red")) else Result.success(TransitPlan(listOf(TransitFixtures.urbana())))
        }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(TransitStatus.ERROR, vm.state.value.transit.status)
        assertNull(vm.state.value.transitTab.timeLabel)
        assertTrue(vm.state.value.routesOnMap.isEmpty())

        fail = false
        vm.onEvent(PlannerEvent.TransitRetry)
        assertEquals(2, transit.requests.size)
        assertEquals(TransitStatus.READY, vm.state.value.transit.status)
    }

    @Test
    fun transporte_una_excepcion_del_repositorio_cuenta_como_fallo() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { throw IllegalStateException("respuesta rota") }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(TransitStatus.ERROR, vm.state.value.transit.status)
    }

    @Test
    fun transporte_sin_rutas_no_es_un_error() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { Result.success(TransitPlan(emptyList())) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        val s = vm.state.value
        assertEquals(TransitStatus.EMPTY, s.transit.status)
        assertNull(s.transitTab.timeLabel)
        assertNull(s.error)
        assertEquals(false, s.offline)
    }

    @Test
    fun transporte_mas_tarde_anade_sin_duplicar() = runTest(testDispatcher) {
        val a = TransitFixtures.urbana(startMin = 26)
        val b = TransitFixtures.urbana(startMin = 36)
        val c = TransitFixtures.urbana(startMin = 46)
        val transit = FakeTransitRepository { r ->
            if (r.cursor == null) Result.success(TransitPlan(listOf(a, b), laterCursor = "c1"))
            else Result.success(TransitPlan(listOf(b, c), laterCursor = null)) // repite la última
        }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        val firstIds = vm.state.value.transit.options.map { it.id }

        vm.onEvent(PlannerEvent.TransitLater)
        assertEquals("c1", transit.requests.last().cursor)
        assertEquals(transit.requests.first().from, transit.requests.last().from)
        val s = vm.state.value.transit
        assertEquals(3, s.options.size)
        assertEquals(firstIds, s.options.take(2).map { it.id })
        assertEquals(3, s.options.map { it.id }.toSet().size)
        assertEquals(false, s.canLoadLater, "sin cursor no hay más")

        // Sin cursor, «Más tarde» ya no pide nada.
        vm.onEvent(PlannerEvent.TransitLater)
        assertEquals(2, transit.requests.size)
    }

    @Test
    fun transporte_mas_tarde_vacio_no_se_queda_cargando_ni_duplica() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { r ->
            if (r.cursor == null) Result.success(TransitPlan(listOf(TransitFixtures.urbana()), laterCursor = "c1"))
            else Result.success(TransitPlan(emptyList(), laterCursor = "c1"))
        }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        vm.onEvent(PlannerEvent.TransitLater)
        val s = vm.state.value.transit
        assertEquals(1, s.options.size)
        assertEquals(false, s.loadingLater)
        assertEquals(false, s.canLoadLater, "una página vacía con el mismo cursor no avanza")
    }

    @Test
    fun transporte_sin_rutas_pero_con_cursor_no_ofrece_mas_tarde() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { Result.success(TransitPlan(emptyList(), laterCursor = "c1")) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(TransitStatus.EMPTY, vm.state.value.transit.status)
        assertEquals(false, vm.state.value.transit.canLoadLater)
    }

    @Test
    fun transporte_fallo_en_mas_tarde_conserva_la_lista() = runTest(testDispatcher) {
        val transit = FakeTransitRepository { r ->
            if (r.cursor == null) Result.success(TransitPlan(listOf(TransitFixtures.urbana()), laterCursor = "c1"))
            else Result.failure(java.io.IOException("sin red"))
        }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        vm.onEvent(PlannerEvent.TransitLater)
        val s = vm.state.value.transit
        assertEquals(TransitStatus.READY, s.status)
        assertEquals(1, s.options.size)
        assertTrue(s.laterFailed)
        assertTrue(s.canLoadLater)
    }

    @Test
    fun transporte_cambiar_destino_con_la_pestana_abierta_vuelve_a_pedir() = runTest(testDispatcher) {
        val placeCache = InMemoryPlaceCache()
        placeCache.put(Place("montiba", "Montíba", LatLng(37.1399, -1.8512), PlaceKind.LOCALIDAD))
        val transit = FakeTransitRepository { Result.success(TransitPlan(listOf(TransitFixtures.urbana()))) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), placeCache = placeCache, transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        vm.onEvent(PlannerEvent.TransitOptionClicked(vm.state.value.transit.options.single().id))

        vm.onEvent(PlannerEvent.DestinationClicked)
        vm.onEvent(PlannerEvent.PlacePicked("montiba"))
        assertEquals(2, transit.requests.size)
        assertEquals(LatLng(37.1399, -1.8512), transit.requests.last().to)
        assertNull(vm.state.value.transit.detail, "el detalle de otro trayecto se cierra")

        // Invertir también es otro trayecto.
        vm.onEvent(PlannerEvent.Swap)
        assertEquals(3, transit.requests.size)
        assertEquals(olmar, transit.requests.last().to)
    }

    @Test
    fun transporte_cambiar_destino_con_otra_pestana_solo_olvida_el_resultado() = runTest(testDispatcher) {
        val placeCache = InMemoryPlaceCache()
        placeCache.put(Place("montiba", "Montíba", LatLng(37.1399, -1.8512), PlaceKind.LOCALIDAD))
        val transit = FakeTransitRepository { Result.success(TransitPlan(listOf(TransitFixtures.urbana()))) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), placeCache = placeCache, transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        vm.onEvent(PlannerEvent.ModeSelected(com.nothingmaps.core.model.TravelMode.COCHE))

        vm.onEvent(PlannerEvent.DestinationClicked)
        vm.onEvent(PlannerEvent.PlacePicked("montiba"))
        assertEquals(1, transit.requests.size, "con la pestaña de coche no se pide transporte")
        assertNull(vm.state.value.transitTab.timeLabel, "el tiempo de otro trayecto ya no vale")

        vm.onEvent(PlannerEvent.TransitSelected)
        assertEquals(2, transit.requests.size)
        assertEquals(LatLng(37.1399, -1.8512), transit.requests.last().to)
    }

    @Test
    fun transporte_sin_origen_no_pide_nada() = runTest(testDispatcher) {
        val transit = FakeTransitRepository()
        val vm = viewModel(nira, FakeLocationProvider(lastKnownFix = null), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        assertTrue(vm.state.value.transitSelected)
        assertTrue(transit.requests.isEmpty())
        assertEquals(TransitStatus.IDLE, vm.state.value.transit.status)
    }

    @Test
    fun transporte_opcion_cancelada_se_marca_y_no_es_la_del_mapa() = runTest(testDispatcher) {
        val cancelada = TransitFixtures.urbana(startMin = 20, cancelled = true)
        val buena = TransitFixtures.urbana(startMin = 30)
        val transit = FakeTransitRepository { Result.success(TransitPlan(listOf(cancelada, buena))) }
        val vm = viewModel(nira, FakeLocationProvider(fixOlmar), transit = transit)
        vm.onEvent(PlannerEvent.TransitSelected)
        val s = vm.state.value.transit
        assertEquals(listOf(true, false), s.options.map { it.cancelled })
        assertEquals(s.options[1].id, s.highlightedId)
    }
}
