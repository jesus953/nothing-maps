package com.nothingmaps.feature.saved.ui

import app.cash.turbine.test
import com.nothingmaps.core.domain.saved.SavedTab
import com.nothingmaps.core.domain.saved.TravelTimesUseCase
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.nav.SearchPurpose
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

private class FakeSavedPlacesRepository : SavedPlacesRepository {
    override val isAvailable = true
    val listsFlow = MutableStateFlow<List<SavedList>>(
        listOf(
            SavedList(SavedListIds.FAVORITOS, "Favoritos", SavedListKind.FAVORITOS, 0, 0),
            SavedList(SavedListIds.QUIERO_IR, "Quiero ir", SavedListKind.QUIERO_IR, 0, 1),
        ),
    )
    val specialFlow = MutableStateFlow<Map<SpecialPlace, SavedPlace>>(emptyMap())
    private val placesByList = mutableMapOf<Long, MutableStateFlow<List<SavedPlace>>>()
    val setSpecialCalls = mutableListOf<Pair<SpecialPlace, Place?>>()
    val deleteListCalls = mutableListOf<Long>()
    val setMembershipCalls = mutableListOf<Pair<Place, Set<Long>>>()

    fun placesFlow(id: Long): MutableStateFlow<List<SavedPlace>> = placesByList.getOrPut(id) { MutableStateFlow(emptyList()) }

    override fun quickAccess(): Flow<List<QuickAccessPlace>> = throw NotImplementedError()
    override fun home(): Flow<QuickAccessPlace?> = throw NotImplementedError()
    override fun savedIds(): Flow<Set<String>> = throw NotImplementedError()
    override fun searchLocal(query: String): Flow<List<SearchResult>> = throw NotImplementedError()
    override suspend fun toggleSaved(place: Place): Boolean = throw NotImplementedError()
    override fun lists(): Flow<List<SavedList>> = listsFlow
    override fun places(listId: Long): Flow<List<SavedPlace>> = placesFlow(listId)
    override fun allSaved(): Flow<List<SavedPlace>> = throw NotImplementedError()
    override fun special(): Flow<Map<SpecialPlace, SavedPlace>> = specialFlow
    override suspend fun get(placeId: String): SavedPlace? = null
    override suspend fun match(place: Place): SavedPlace? = null
    override suspend fun setMembership(place: Place, listIds: Set<Long>) {
        setMembershipCalls += place to listIds
    }
    override suspend fun setSpecial(kind: SpecialPlace, place: Place?) {
        setSpecialCalls += kind to place
    }
    override suspend fun setPreferredMode(placeId: String, mode: TravelMode?) = Unit
    override suspend fun createList(name: String): Long = 99L
    override suspend fun renameList(id: Long, name: String) = Unit
    override suspend fun deleteList(id: Long) {
        deleteListCalls += id
    }
    override suspend fun remove(placeId: String) = Unit
}

private class FakeUserMarkersRepository : UserMarkersRepository {
    override val isAvailable = true
    val markersFlow = MutableStateFlow<List<UserMarker>>(emptyList())
    override fun markers(): Flow<List<UserMarker>> = markersFlow
    override fun search(query: String): Flow<List<UserMarker>> = throw NotImplementedError()
    override suspend fun get(id: String): UserMarker? = null
    override suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker = throw NotImplementedError()
    override suspend fun update(id: String, icon: MarkerIcon, name: String?) = Unit
    override suspend fun delete(id: String): UserMarker? = null
    override suspend fun restore(marker: UserMarker) = Unit
}

private class FakeTripHistoryRepository : TripHistoryRepository {
    val tripsFlow = MutableStateFlow<List<SavedTrip>>(emptyList())
    override fun trips(): Flow<List<SavedTrip>> = tripsFlow
    override suspend fun get(id: String): SavedTrip? = tripsFlow.value.firstOrNull { it.id == id }

    /** Inserta o sustituye por [SavedTrip.id] (mismo contrato que `RoomTripHistoryRepository`): lo necesita
     *  `borrar_ruta_con_deshacer_la_restaura` (G.10), que restaura con `save` tras un `delete`. */
    override suspend fun save(trip: SavedTrip) {
        tripsFlow.value = tripsFlow.value.filterNot { it.id == trip.id } + trip
    }
    override suspend fun delete(id: String) {
        tripsFlow.value = tripsFlow.value.filterNot { it.id == id }
    }
}

private class FakeLocationProvider(private val fix: LocationFix?) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = throw NotImplementedError()
    override fun compassHeading(): Flow<Float> = throw NotImplementedError()
    override suspend fun lastKnown(): LocationFix? = fix
    override fun hasPermission(): Boolean = true
}

private class FakePlaceCache : PlaceCache {
    private val places = mutableMapOf<String, Place>()
    override fun put(place: Place) {
        places[place.id] = place
    }
    override fun get(id: String): Place? = places[id]
}

/** [RoutingRepository] de prueba: siempre encuentra ruta, con la duración fija que se le pida. */
private class FakeRoutingRepository(private val durationS: Double = 420.0) : RoutingRepository {
    override suspend fun routes(request: RouteRequest): Result<List<Route>> = Result.success(
        listOf(
            Route(
                id = "r", mode = request.mode, origin = request.origin, destination = request.destination,
                geometry = listOf(request.origin.position, request.destination.position),
                lengthM = 100.0, durationS = durationS, legs = emptyList(), maneuvers = emptyList(),
            ),
        ),
    )
    override suspend fun elevation(route: Route) = error("no se usa en este test")
    override suspend fun attributes(route: Route) = error("no se usa en este test")
    override suspend fun elevationFor(geometry: List<LatLng>) = error("no se usa en este test")
}

private val origin = LatLng(37.1524, -1.8945)

private fun place(id: String, position: LatLng = LatLng(37.1600, -1.8945)) =
    Place(id = id, name = id, position = position, kind = PlaceKind.POI)

private fun savedPlace(id: String, listIds: Set<Long> = setOf(SavedListIds.FAVORITOS), special: SpecialPlace? = null) = SavedPlace(
    place = place(id), listIds = listIds, special = special, preferredMode = null, savedAtMs = 0L,
)

private fun trip(id: String, savedName: String?, endedAtMs: Long) = SavedTrip(
    id = id, mode = TravelMode.BICI, startedAtMs = endedAtMs - 1_000L, endedAtMs = endedAtMs, arrived = true,
    destinationName = "Destino $id", trackPolyline6 = "", distanceM = 6_400.0, movingTimeS = 1_680.0, elapsedS = 1_700.0,
    avgSpeedKmh = 13.7, maxSpeedKmh = 30.0, savedName = savedName,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SavedViewModelTest {

    private lateinit var savedPlacesRepo: FakeSavedPlacesRepository
    private lateinit var userMarkersRepo: FakeUserMarkersRepository
    private lateinit var tripHistoryRepo: FakeTripHistoryRepository
    private lateinit var placeCache: FakePlaceCache

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        savedPlacesRepo = FakeSavedPlacesRepository()
        userMarkersRepo = FakeUserMarkersRepository()
        tripHistoryRepo = FakeTripHistoryRepository()
        placeCache = FakePlaceCache()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(fix: LocationFix? = LocationFix(origin, 5f, null, null, 0L), durationS: Double = 420.0) = SavedViewModel(
        savedPlacesRepo, userMarkersRepo, tripHistoryRepo, FakeLocationProvider(fix),
        TravelTimesUseCase(FakeRoutingRepository(durationS)), placeCache,
    )

    @Test
    fun contadores_de_pildoras() {
        savedPlacesRepo.listsFlow.value = listOf(
            SavedList(SavedListIds.FAVORITOS, "Favoritos", SavedListKind.FAVORITOS, 4, 0),
            SavedList(SavedListIds.QUIERO_IR, "Quiero ir", SavedListKind.QUIERO_IR, 7, 1),
        )
        userMarkersRepo.markersFlow.value = (1..5).map { UserMarker("m$it", LatLng(37.0, -1.0), MarkerIcon.PUNTO, null, null, 0L, 0L) }
        tripHistoryRepo.tripsFlow.value = listOf(
            trip("t1", "Ruta 1", 300L), trip("t2", "Ruta 2", 200L), trip("t3", "Ruta 3", 100L), trip("t4", null, 50L),
        )

        val vm = viewModel()

        val labels = vm.state.value.tabs.associate { it.ui.label to it.ui.count }
        assertEquals(mapOf("Favoritos" to 4, "Quiero ir" to 7, "Rutas" to 3, "Marcadores" to 5), labels)
    }

    @Test
    fun casa_y_trabajo_solo_se_pintan_en_favoritos() {
        savedPlacesRepo.specialFlow.value = mapOf(SpecialPlace.CASA to savedPlace("osm:casa", special = SpecialPlace.CASA))

        val vm = viewModel()

        assertEquals("osm:casa", vm.state.value.home?.placeId)

        vm.onEvent(SavedEvent.TabSelected(SavedTab.Rutas))

        assertNull(vm.state.value.home)
    }

    @Test
    fun anadir_casa_pide_elegirla_y_specialPicked_la_guarda() = runTest {
        val vm = viewModel()

        vm.effects.test {
            vm.onEvent(SavedEvent.SpecialClicked(SpecialPlace.CASA))
            assertEquals(SavedEffect.PickSpecial(SearchPurpose.ELEGIR_CASA), awaitItem())
        }

        val picked = place("osm:mi-casa")
        placeCache.put(picked)
        vm.onEvent(SavedEvent.SpecialPicked(SpecialPlace.CASA, picked.id))

        assertEquals(SpecialPlace.CASA to picked, savedPlacesRepo.setSpecialCalls.last())
    }

    @Test
    fun tiempos_con_travel_times_use_case() {
        savedPlacesRepo.placesFlow(SavedListIds.FAVORITOS).value = listOf(savedPlace("osm:cerca"))

        val vm = viewModel(durationS = 420.0)

        val card = vm.state.value.places.single()
        assertEquals("7 min", card.timeLabel)
        assertEquals(TravelMode.PIE, card.timeMode)
    }

    @Test
    fun rutas_es_guardadas_mas_historial_ordenados() {
        val trips = listOf(trip("t1", "Ruta 1", 300L), trip("t2", null, 200L), trip("t3", "Ruta 3", 100L))
        tripHistoryRepo.tripsFlow.value = trips

        val vm = viewModel()
        vm.onEvent(SavedEvent.TabSelected(SavedTab.Rutas))

        assertEquals(listOf("t1", "t3"), vm.state.value.savedRoutes.map { it.tripId })
        assertEquals(listOf("t1", "t2", "t3"), vm.state.value.history.map { it.tripId })
    }

    @Test
    fun borrar_ruta_con_deshacer_la_restaura() {
        val t1 = trip("t1", "Ruta 1", 300L)
        tripHistoryRepo.tripsFlow.value = listOf(t1)
        val vm = viewModel()
        vm.onEvent(SavedEvent.TabSelected(SavedTab.Rutas))

        vm.onEvent(SavedEvent.RouteDeleted("t1"))

        assertEquals(emptyList<String>(), tripHistoryRepo.tripsFlow.value.map { it.id })
        assertEquals("Ruta borrada", vm.state.value.undo?.message)

        vm.onEvent(SavedEvent.UndoClicked)

        assertEquals(listOf(t1), tripHistoryRepo.tripsFlow.value)
        assertNull(vm.state.value.undo)
    }

    @Test
    fun borrar_lista_propia_si_favoritos_no() {
        savedPlacesRepo.listsFlow.value = savedPlacesRepo.listsFlow.value +
            SavedList(10L, "Deportes", SavedListKind.PROPIA, 0, 2)
        val vm = viewModel()

        vm.onEvent(SavedEvent.DeleteList(10L))
        assertEquals(listOf(10L), savedPlacesRepo.deleteListCalls)

        vm.onEvent(SavedEvent.DeleteList(SavedListIds.FAVORITOS))
        vm.onEvent(SavedEvent.DeleteList(SavedListIds.QUIERO_IR))
        assertEquals(listOf(10L), savedPlacesRepo.deleteListCalls)
    }
}
