package com.nothingmaps.feature.place

import app.cash.turbine.test
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceDetails
import com.nothingmaps.core.model.PlaceDetailsRepository
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.WheelchairAccess
import java.time.LocalDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Tests de [PlaceSheetViewModel] (G.7, plan-guardados.md §2.7): nombre/categoría/dirección/distancia desde
 * [InMemoryPlaceCache], estrella con [com.nothingmaps.core.domain.saved.SaveToListController], «Cómo llegar» y
 * «Compartir». Sin Robolectric: [LocationProvider]/[GeocoderRepository]/[SavedPlacesRepository] son fakes en
 * memoria, igual que `ExploreViewModelTest`/`PlannerViewModelTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceSheetViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val olmar = LatLng(37.1524, -1.8945)
    private val cafePlaza = Place(
        id = "osm:N100",
        name = "Café Plaza",
        position = LatLng(37.15300, -1.89400),
        kind = PlaceKind.POI,
        category = null,
        categoryLabel = "Café",
        locality = "Olmar",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        placeCache: InMemoryPlaceCache = InMemoryPlaceCache(),
        saved: FakeSaved = FakeSaved(emptyList()),
        lastKnown: LocationFix? = LocationFix(olmar, 5f, null, null, 0L),
        geocoder: FakeGeocoder = FakeGeocoder(),
        details: FakeDetails = FakeDetails(),
        transit: FakeTransit = FakeTransit(),
    ) = PlaceSheetViewModel(
        placeCache = placeCache,
        savedPlaces = saved,
        locationProvider = FakeLocation(lastKnown),
        resolvePlaceName = ResolvePlaceNameUseCase(geocoder),
        placeDetails = details,
        transit = transit,
    ).apply { now = { saturdayNoon } }

    // Sábado 3-oct-2026 a las 12:00.
    private val saturdayNoon = LocalDateTime.of(2026, 10, 3, 12, 0)

    @Test
    fun carga_el_lugar_de_la_cache_con_categoria_localidad_y_distancia() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache)

        vm.state.test {
            assertTrue(awaitItem().loading)
            vm.load(cafePlaza.id)
            val state = awaitItem()
            assertEquals("Café Plaza", state.title)
            assertEquals("Café · Olmar", state.subtitle)
            assertTrue(state.canSave)
            assertFalse(state.loading)
            assertTrue(state.distance != null, "con última posición conocida, la distancia no debe faltar")
        }
    }

    @Test
    fun sin_nombre_en_cache_lo_resuelve_con_resolve_place_name_use_case() = runTest(dispatcher) {
        val punto = Place(id = "geo:37.15240,-1.89450", name = "", position = LatLng(37.15240, -1.89450), kind = PlaceKind.PUNTO_MARCADO)
        val cache = InMemoryPlaceCache().apply { put(punto) }
        val geocoder = FakeGeocoder(reverseResult = Place("osm:N1", "Fuente morisca", punto.position, PlaceKind.POI))
        val vm = viewModel(placeCache = cache, geocoder = geocoder)

        vm.state.test {
            awaitItem() // inicial (loading)
            vm.load(punto.id)
            assertEquals("Fuente morisca", awaitItem().title)
        }
    }

    @Test
    fun sin_lugar_en_cache_ni_id_geo_se_queda_sin_datos_y_sin_poder_pedir_ruta() = runTest(dispatcher) {
        val vm = viewModel()

        vm.state.test {
            awaitItem()
            vm.load("osm:N999")
            val state = awaitItem()
            assertFalse(state.canSave)
            assertFalse(state.loading)
        }
    }

    @Test
    fun la_estrella_guarda_en_favoritos_y_muestra_el_toast_cambiar() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val saved = FakeSaved(emptyList())
        val vm = viewModel(placeCache = cache, saved = saved)
        vm.load(cafePlaza.id)

        vm.state.test {
            val loaded = awaitItem()
            assertFalse(loaded.isSaved)

            vm.onEvent(PlaceSheetEvent.StarClicked)

            // La píldora aparece primero («Guardado en Favoritos · CAMBIAR»); el refresco de `isSaved` (una
            // segunda corrutina) llega en la emisión siguiente.
            val toastState = awaitItem()
            assertEquals(PlaceToastAction.CAMBIAR, toastState.toast?.action)
            assertEquals("CAMBIAR", toastState.toast?.undo?.actionLabel)

            val savedState = awaitItem()
            assertTrue(savedState.isSaved)
        }
    }

    @Test
    fun cambiar_abre_la_hoja_guardar_en_con_las_listas() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val saved = FakeSaved(emptyList())
        val vm = viewModel(placeCache = cache, saved = saved)
        vm.load(cafePlaza.id)

        vm.state.test {
            awaitItem()
            vm.onEvent(PlaceSheetEvent.ChangeListsClicked)
            val state = awaitItem()
            assertEquals(cafePlaza.id, state.saveTargets?.place?.id)

            vm.onEvent(PlaceSheetEvent.Dismiss) // con la hoja abierta, la cierra sin cerrar toda la ficha
            assertNull(awaitItem().saveTargets)
        }
    }

    @Test
    fun como_llegar_emite_el_destino_con_coordenadas_y_nombre() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache)
        vm.load(cafePlaza.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.Directions)
            val effect = awaitItem() as PlaceSheetEffect.Directions
            assertEquals(cafePlaza.id, effect.dest.destPlaceId)
            assertEquals("Café Plaza", effect.dest.destName)
            assertEquals(cafePlaza.position.lat, effect.dest.destLat)
            assertEquals(cafePlaza.position.lon, effect.dest.destLon)
        }
    }

    @Test
    fun compartir_incluye_el_nombre_y_el_enlace_geo() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache)
        vm.load(cafePlaza.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.Share)
            val effect = awaitItem() as PlaceSheetEffect.ShareText
            assertTrue(effect.text.startsWith("Café Plaza"))
            assertTrue(effect.text.contains("geo:${cafePlaza.position.lat},${cafePlaza.position.lon}"))
        }
    }

    @Test
    fun dismiss_sin_hoja_guardar_en_abierta_cierra_toda_la_ficha() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache)
        vm.load(cafePlaza.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.Dismiss)
            assertEquals(PlaceSheetEffect.Close, awaitItem())
        }
    }


    // ---- Datos de OSM en la ficha --------------------------------------------------------------------------

    private val movistarTags = PlaceDetails(
        place = cafePlaza,
        openingHoursRaw = "Mo-Fr 09:00-14:00,17:00-20:00; Sa 09:00-14:00",
        phone = "+34950617001",
        website = "https://tiendas.movistar.es/almeria/nira/tienda-movistar-las-marinas",
        categoryLabel = "Telecomunicaciones",
        address = "Ronda de las Buganvillas · 04621 Nira Playa",
        cuisine = "Española · Tapas",
        wheelchair = WheelchairAccess.SI,
        description = "Tienda oficial",
        wikipediaUrl = "https://es.wikipedia.org/wiki/Movistar",
    )

    @Test
    fun la_ficha_se_pinta_con_lo_basico_y_se_enriquece_con_las_etiquetas_osm() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, details = FakeDetails(Result.success(movistarTags)))

        vm.load(cafePlaza.id)

        val state = vm.state.value
        assertEquals("Telecomunicaciones · Olmar", state.subtitle)
        val info = state.info
        assertEquals("Mo-Fr 09:00-14:00,17:00-20:00; Sa 09:00-14:00", info.hoursRaw)
        // Sábado 12:00: abierto hasta las 14:00.
        assertTrue(info.openState!!.isOpen)
        assertEquals(14, info.openState!!.nextChange!!.hour)
        assertFalse(info.alwaysOpen)
        assertEquals("+34950617001", info.phone)
        assertEquals("Ronda de las Buganvillas · 04621 Nira Playa", info.address)
        assertEquals("Española · Tapas", info.cuisine)
        assertEquals(WheelchairAccess.SI, info.wheelchair)
        assertEquals(8, info.rowCount) // horario, dirección, teléfono, web, cocina, accesibilidad, descripción, wikipedia
        // La categoría afinada y la dirección también quedan en la caché (y por tanto en lo que se guarda).
        assertEquals("Telecomunicaciones", cache.get(cafePlaza.id)?.categoryLabel)
    }

    @Test
    fun sin_red_la_ficha_se_queda_con_lo_basico_y_sin_avisos() = runTest(dispatcher) {
        val withAddress = cafePlaza.copy(address = "Calle Mayor, 3")
        val cache = InMemoryPlaceCache().apply { put(withAddress) }
        val vm = viewModel(placeCache = cache, details = FakeDetails(Result.failure(java.io.IOException("sin conexión"))))

        vm.load(cafePlaza.id)

        val state = vm.state.value
        assertEquals("Café Plaza", state.title)
        assertEquals("Café · Olmar", state.subtitle)
        assertEquals("Calle Mayor, 3", state.info.address) // lo que ya sabía el Place
        assertNull(state.info.phone)
        assertNull(state.info.hoursRaw)
        assertEquals(1, state.info.rowCount)
        assertNull(state.toast)
    }

    @Test
    fun horario_que_no_se_entiende_se_enseña_tal_cual() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val odd = movistarTags.copy(openingHoursRaw = "Mo-Fr sunrise-sunset")
        val vm = viewModel(placeCache = cache, details = FakeDetails(Result.success(odd)))

        vm.load(cafePlaza.id)

        assertEquals("Mo-Fr sunrise-sunset", vm.state.value.info.hoursRaw)
        assertNull(vm.state.value.info.openState)
    }

    @Test
    fun veinticuatro_siete_es_abierto_siempre() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, details = FakeDetails(Result.success(movistarTags.copy(openingHoursRaw = "24/7"))))

        vm.load(cafePlaza.id)

        assertTrue(vm.state.value.info.alwaysOpen)
        assertNull(vm.state.value.info.openState)
    }

    @Test
    fun tocar_telefono_y_web_emiten_marcar_y_abrir_url() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, details = FakeDetails(Result.success(movistarTags)))
        vm.load(cafePlaza.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.PhoneClicked)
            assertEquals(PlaceSheetEffect.Dial("+34950617001"), awaitItem())
            vm.onEvent(PlaceSheetEvent.WebsiteClicked)
            assertEquals(
                PlaceSheetEffect.OpenUrl("https://tiendas.movistar.es/almeria/nira/tienda-movistar-las-marinas"),
                awaitItem(),
            )
            vm.onEvent(PlaceSheetEvent.WikipediaClicked)
            assertEquals(PlaceSheetEffect.OpenUrl("https://es.wikipedia.org/wiki/Movistar"), awaitItem())
        }
    }

    @Test
    fun tocar_telefono_sin_datos_no_hace_nada() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache)
        vm.load(cafePlaza.id)

        vm.effects.test {
            vm.onEvent(PlaceSheetEvent.PhoneClicked)
            expectNoEvents()
        }
    }

    internal class FakeDetails(private val result: Result<PlaceDetails> = Result.failure(IllegalStateException("sin datos"))) : PlaceDetailsRepository {
        override suspend fun details(place: Place): Result<PlaceDetails> = result.map { it.copy(place = place) }
    }

    internal class FakeLocation(private val last: LocationFix?) : LocationProvider {
        override fun fixes(intervalMs: Long): Flow<LocationFix> = kotlinx.coroutines.flow.emptyFlow()
        override fun compassHeading(): Flow<Float> = kotlinx.coroutines.flow.emptyFlow()
        override suspend fun lastKnown(): LocationFix? = last
        override fun hasPermission(): Boolean = true
    }

    internal class FakeGeocoder(private val reverseResult: Place? = null) : GeocoderRepository {
        override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> = Result.success(emptyList())
        override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int): Result<List<SearchResult>> =
            Result.success(emptyList())
        override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(reverseResult)
    }

    /** Guardados en memoria: lo que `SaveToListController`/`PlaceSheetViewModel` necesitan (mismo patrón que
     *  `SearchViewModelTest.FakeSaved`/`PlannerViewModelTest`). */
    internal class FakeSaved(places: List<SavedPlace>) : SavedPlacesRepository {
        val all = MutableStateFlow(places)
        override val isAvailable = true
        override fun quickAccess(): Flow<List<QuickAccessPlace>> = flowOf(emptyList())
        override fun home(): Flow<QuickAccessPlace?> = flowOf(null)
        override fun savedIds(): Flow<Set<String>> = all.map { l -> l.map { it.place.id }.toSet() }
        override fun searchLocal(query: String): Flow<List<SearchResult>> = flowOf(emptyList())
        override suspend fun toggleSaved(place: Place): Boolean {
            val saved = all.value.none { it.place.id == place.id }
            all.value = if (saved) {
                all.value + SavedPlace(place, setOf(1L), null, null, 0L)
            } else {
                all.value.filterNot { it.place.id == place.id }
            }
            return saved
        }
        override fun lists(): Flow<List<SavedList>> = flowOf(emptyList())
        override fun places(listId: Long): Flow<List<SavedPlace>> = flowOf(emptyList())
        override fun allSaved(): Flow<List<SavedPlace>> = all
        override fun special(): Flow<Map<SpecialPlace, SavedPlace>> =
            all.map { l -> l.filter { it.special != null }.associateBy { it.special!! } }
        override suspend fun get(placeId: String): SavedPlace? = all.value.firstOrNull { it.place.id == placeId }
        override suspend fun match(place: Place): SavedPlace? = get(place.id)
        override suspend fun setMembership(place: Place, listIds: Set<Long>) = Unit
        override suspend fun setSpecial(kind: SpecialPlace, place: Place?) = Unit
        override suspend fun setPreferredMode(placeId: String, mode: TravelMode?) = Unit
        override suspend fun createList(name: String): Long = 0
        override suspend fun renameList(id: Long, name: String) = Unit
        override suspend fun deleteList(id: Long) = Unit
        override suspend fun remove(placeId: String) = Unit
    }
}
