package com.nothingmaps.feature.search.search

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.TextMatch
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SearchSource
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.ui.icons.MarkerIcons
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private class FakeLocation(private val last: LocationFix?) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = emptyFlow()
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = last
    override fun hasPermission(): Boolean = true
}

private class FakeGeocoder(var results: List<SearchResult> = emptyList()) : GeocoderRepository {
    val queries = mutableListOf<String>()
    override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> {
        queries += query
        return Result.success(results)
    }
    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int) = Result.success(emptyList<SearchResult>())
    override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(null)
}

/** Guardados en memoria: solo lo que Buscar usa (searchLocal, special); el resto no se llama. */
private class FakeSaved(places: List<SavedPlace>) : SavedPlacesRepository {
    val all = MutableStateFlow(places)
    override val isAvailable = true
    override fun quickAccess(): Flow<List<QuickAccessPlace>> = flowOf(emptyList())
    override fun home(): Flow<QuickAccessPlace?> = flowOf(null)
    override fun savedIds(): Flow<Set<String>> = all.map { l -> l.map { it.place.id }.toSet() }
    override fun searchLocal(query: String): Flow<List<SearchResult>> = all.map { l ->
        l.filter { TextMatch.matches(it.place.name, query) }.map { SearchResult(it.place, null, SearchSource.GUARDADO) }
    }
    override suspend fun toggleSaved(place: Place): Boolean = error("no se usa")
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

private class FakeMarkers(markers: List<UserMarker>) : UserMarkersRepository {
    val all = MutableStateFlow(markers)
    override val isAvailable = true
    override fun markers(): Flow<List<UserMarker>> = all
    override fun search(query: String): Flow<List<UserMarker>> = all.map { l ->
        l.filter { TextMatch.matches(it.name.orEmpty(), query) || TextMatch.matches(it.address.orEmpty(), query) }
    }
    override suspend fun get(id: String): UserMarker? = all.value.firstOrNull { it.id == id }
    override suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker = error("no se usa")
    override suspend fun update(id: String, icon: MarkerIcon, name: String?) = Unit
    override suspend fun delete(id: String): UserMarker? = null
    override suspend fun restore(marker: UserMarker) = Unit
}

private class FakePrefs(openSheet: Boolean = true) : AppPreferences {
    val open = MutableStateFlow(openSheet)
    override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
    override val units: Flow<Units> = flowOf(Units.KM)
    override val houseNumbers: Flow<Boolean> = flowOf(true)
    override val openPlaceSheet: Flow<Boolean> = open
    override suspend fun setOpenPlaceSheet(enabled: Boolean) { open.value = enabled }
    override fun fontPath(role: FontRole): Flow<String?> = flowOf(null)
    override suspend fun setFontPath(role: FontRole, path: String?) = Unit
}

/**
 * G.9 (plan-guardados, fila G.9): en Buscar, guardados y marcadores primero (con estrella o su icono), sin repetir
 * el mismo sitio de Photon, y los propósitos DESTINO / ELEGIR_CASA devuelven el id elegido.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context = RuntimeEnvironment.getApplication()
    private val olmar = LatLng(37.1524, -1.8945)

    private val cafePlaza = Place("osm:N100", "Café Plaza", LatLng(37.15300, -1.89400), PlaceKind.POI, locality = "Olmar")
    private val cafeOtro = Place("osm:N200", "Cafetería La Esquina", LatLng(37.16000, -1.90000), PlaceKind.POI, locality = "Olmar")
    private val casaJuan = UserMarker("uuid-1", LatLng(37.15500, -1.89000), MarkerIcon.CORAZON, "Casa de Juan", "Calle Mayor, 3", 0, 0)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun saved(place: Place, special: SpecialPlace? = null) =
        SavedPlace(place, setOf(SavedListIds.FAVORITOS), special, null, 0L)

    private fun vm(
        purpose: SearchPurpose = SearchPurpose.DESTINO,
        geocoder: FakeGeocoder = FakeGeocoder(),
        savedPlaces: List<SavedPlace> = emptyList(),
        markers: List<UserMarker> = emptyList(),
        prefs: FakePrefs = FakePrefs(),
        placeCache: InMemoryPlaceCache = InMemoryPlaceCache(),
    ) = SearchViewModel(
        context = context,
        savedStateHandle = SavedStateHandle(mapOf("purpose" to purpose)),
        geocoder = geocoder,
        placeCache = placeCache,
        locationProvider = FakeLocation(LocationFix(olmar, 5f, null, null, 0L)),
        savedPlaces = FakeSaved(savedPlaces),
        userMarkers = FakeMarkers(markers),
        preferences = prefs,
        voiceReply = com.nothingmaps.feature.search.voice.VoiceReply(context, com.nothingmaps.core.ui.audio.HeraClips(context)),
    )

    @Test
    fun caf_con_cafe_plaza_guardado_sale_primero_con_estrella() = runTest(dispatcher) {
        val geocoder = FakeGeocoder(listOf(SearchResult(cafeOtro, 900.0, SearchSource.REMOTO)))
        val vm = vm(geocoder = geocoder, savedPlaces = listOf(saved(cafePlaza)))

        vm.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)

        val s = vm.state.value.suggestions
        assertEquals(listOf("Café Plaza", "Cafetería La Esquina"), s.map { it.title })
        assertEquals(SuggestionKind.GUARDADO, s[0].kind)
        assertEquals(NIcons.estrellaLlena, s[0].icon)
        assertEquals(NColors.amarillo, s[0].iconTint)
        assertEquals(listOf(0..2), s[0].match)
        assertEquals(SuggestionKind.REMOTO, s[1].kind)
    }

    @Test
    fun cafe_sin_tilde_encuentra_y_resalta_el_guardado() = runTest(dispatcher) {
        val vm = vm(savedPlaces = listOf(saved(cafePlaza)))

        vm.onEvent(SearchEvent.QueryChanged("cafe"))
        advanceTimeBy(300)

        val first = vm.state.value.suggestions.first()
        assertEquals("Café Plaza", first.title)
        assertEquals(listOf(0..3), first.match)
    }

    @Test
    fun casa_y_trabajo_llevan_su_icono_amarillo() = runTest(dispatcher) {
        val vm = vm(savedPlaces = listOf(saved(cafePlaza, SpecialPlace.CASA)))

        vm.onEvent(SearchEvent.QueryChanged("plaza"))
        advanceTimeBy(300)

        val first = vm.state.value.suggestions.first()
        assertEquals(NIcons.casa, first.icon)
        assertEquals(NColors.amarillo, first.iconTint)
    }

    @Test
    fun marcador_casa_de_juan_sale_al_buscar_juan_con_su_icono() = runTest(dispatcher) {
        val vm = vm(markers = listOf(casaJuan))

        vm.onEvent(SearchEvent.QueryChanged("juan"))
        advanceTimeBy(300)

        val first = vm.state.value.suggestions.first()
        assertEquals("mk:uuid-1", first.placeId)
        assertEquals("Casa de Juan", first.title)
        assertEquals(SuggestionKind.MARCADOR, first.kind)
        assertEquals(MarkerIcons.drawable(MarkerIcon.CORAZON), first.icon)
        assertEquals("Calle Mayor, 3", first.subtitle)
        assertEquals(listOf(8..11), first.match)
    }

    @Test
    fun sin_duplicado_con_photon_por_id_ni_por_distancia_y_nombre() = runTest(dispatcher) {
        // El mismo café tocado en el mapa («geo:») y guardado; Photon lo devuelve como «osm:» a 5 m.
        val cafeDelMapa = cafePlaza.copy(id = "geo:37.15300,-1.89400")
        val cafePhoton = cafePlaza.copy(id = "osm:N999", position = LatLng(37.15304, -1.89400))
        val geocoder = FakeGeocoder(
            listOf(
                SearchResult(cafePhoton, 100.0, SearchSource.REMOTO),
                SearchResult(cafeOtro, 900.0, SearchSource.REMOTO),
            ),
        )
        val vm = vm(geocoder = geocoder, savedPlaces = listOf(saved(cafeDelMapa)))

        vm.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)

        val titles = vm.state.value.suggestions.map { it.title }
        assertEquals(listOf("Café Plaza", "Cafetería La Esquina"), titles)
        assertEquals("geo:37.15300,-1.89400", vm.state.value.suggestions[0].placeId)

        // Mismo id: tampoco se repite.
        geocoder.results = listOf(SearchResult(cafePlaza, 100.0, SearchSource.REMOTO))
        val vm2 = vm(geocoder = geocoder, savedPlaces = listOf(saved(cafePlaza)))
        vm2.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)
        assertEquals(listOf("osm:N100"), vm2.state.value.suggestions.map { it.placeId })
    }

    @Test
    fun como_mucho_tres_locales_arriba() = runTest(dispatcher) {
        val many = (1..5).map { i -> saved(Place("osm:N$i", "Café $i", LatLng(37.15 + i * 0.01, -1.89), PlaceKind.POI)) }
        val vm = vm(savedPlaces = many, markers = listOf(casaJuan.copy(name = "Café de Juan")))

        vm.onEvent(SearchEvent.QueryChanged("cafe"))
        advanceTimeBy(300)

        assertEquals(3, vm.state.value.suggestions.count { it.kind != SuggestionKind.REMOTO })
    }

    @Test
    fun destino_con_ficha_activada_devuelve_el_id_y_deja_el_lugar_en_cache() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache()
        val vm = vm(savedPlaces = listOf(saved(cafePlaza)), placeCache = cache, prefs = FakePrefs(openSheet = true))
        val effects = mutableListOf<SearchEffect>()
        backgroundScope.launch { vm.effects.collect { effects += it } }

        vm.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)
        vm.onEvent(SearchEvent.SuggestionClicked("osm:N100"))

        assertEquals(listOf<SearchEffect>(SearchEffect.ReturnPicked("osm:N100")), effects)
        assertEquals(cafePlaza, cache.get("osm:N100"))
    }

    @Test
    fun destino_con_ficha_desactivada_abre_el_planificador_con_coordenadas() = runTest(dispatcher) {
        val vm = vm(markers = listOf(casaJuan), prefs = FakePrefs(openSheet = false))
        val effects = mutableListOf<SearchEffect>()
        backgroundScope.launch { vm.effects.collect { effects += it } }

        vm.onEvent(SearchEvent.QueryChanged("juan"))
        advanceTimeBy(300)
        vm.onEvent(SearchEvent.SuggestionClicked("mk:uuid-1"))

        val open = effects.single() as SearchEffect.OpenPlanner
        assertEquals("mk:uuid-1", open.dest.destPlaceId)
        assertEquals("Casa de Juan", open.dest.destName)
        assertEquals(casaJuan.position.lat, open.dest.destLat)
        assertEquals(casaJuan.position.lon, open.dest.destLon)
    }

    @Test
    fun elegir_casa_devuelve_el_id_elegido() = runTest(dispatcher) {
        val cache = InMemoryPlaceCache()
        val geocoder = FakeGeocoder(listOf(SearchResult(cafeOtro, 900.0, SearchSource.REMOTO)))
        val vm = vm(purpose = SearchPurpose.ELEGIR_CASA, geocoder = geocoder, placeCache = cache)
        val effects = mutableListOf<SearchEffect>()
        backgroundScope.launch { vm.effects.collect { effects += it } }

        assertEquals(SearchPurpose.ELEGIR_CASA, vm.state.value.purpose)
        vm.onEvent(SearchEvent.QueryChanged("cafeteria"))
        advanceTimeBy(300)
        vm.onEvent(SearchEvent.SuggestionClicked("osm:N200"))

        assertEquals(listOf<SearchEffect>(SearchEffect.ReturnPicked("osm:N200")), effects)
        assertEquals(cafeOtro, cache.get("osm:N200"))
    }

    @Test
    fun borrar_y_volver_a_escribir_lo_mismo_vuelve_a_buscar() = runTest(dispatcher) {
        val geocoder = FakeGeocoder(listOf(SearchResult(cafeOtro, 900.0, SearchSource.REMOTO)))
        val vm = vm(geocoder = geocoder)

        vm.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)
        vm.onEvent(SearchEvent.QueryChanged("c"))
        advanceTimeBy(300)
        assertTrue(vm.state.value.suggestions.isEmpty())
        vm.onEvent(SearchEvent.QueryChanged("caf"))
        advanceTimeBy(300)

        assertEquals(listOf("Cafetería La Esquina"), vm.state.value.suggestions.map { it.title })
        assertEquals(2, geocoder.queries.size)
    }
}
