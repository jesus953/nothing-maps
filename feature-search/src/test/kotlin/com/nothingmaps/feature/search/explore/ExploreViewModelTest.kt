package com.nothingmaps.feature.search.explore

import android.Manifest
import android.app.Application
import android.location.LocationManager
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.map.MapPoi
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.map.location.LocationAvailability
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Píldora «Ubicación desactivada» y primer encuadre de Explorar (fallo del tester 2026-09-26: ubicación del sistema
 * apagada y sin fix previo → mapamundi sin píldora). `LocationAvailability` es la real, sobre el permiso y la
 * ubicación del sistema de Robolectric; el VM se crea SIN que la pantalla mande `PermissionResult`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExploreViewModelTest {

    private val app: Application = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun system(permission: Boolean, locationOn: Boolean) {
        val permissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (permission) shadowOf(app).grantPermissions(*permissions) else shadowOf(app).denyPermissions(*permissions)
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(locationOn)
    }

    private fun viewModel(
        lastKnown: LocationFix? = null,
        placeCache: InMemoryPlaceCache = InMemoryPlaceCache(),
        preferences: FakeAppPreferences = FakeAppPreferences(),
        savedPlaces: FakeSavedPlacesRepository = FakeSavedPlacesRepository(emptyList()),
    ) = ExploreViewModel(
        locationProvider = FakeLocationProvider(lastKnown),
        availability = LocationAvailability(app),
        userMarkers = FakeUserMarkersRepository(),
        resolvePlaceName = ResolvePlaceNameUseCase(FakeGeocoderRepository()),
        placeCache = placeCache,
        preferences = preferences,
        savedPlaces = savedPlaces,
        speedCameras = object : com.nothingmaps.core.model.SpeedCameraRepository {
            override suspend fun inBounds(south: Double, west: Double, north: Double, east: Double) =
                emptyList<com.nothingmaps.core.model.SpeedCamera>()
        },
    )

    @Test
    fun sistema_apagado_y_sin_last_known_muestra_la_pildora_y_arranca_en_espana_a_zoom_5() {
        system(permission = true, locationOn = false)

        val state = viewModel(lastKnown = null).state.value

        assertTrue(state.locationOff, "la píldora debe verse sin esperar a PermissionResult")
        assertTrue(state.systemLocationOff)
        assertEquals(FALLBACK_CAMERA, state.initialCamera)
        assertEquals(FALLBACK_ZOOM, state.initialZoom)
    }

    @Test
    fun sistema_apagado_con_last_known_arranca_en_ella_a_zoom_16_con_la_pildora() {
        system(permission = true, locationOn = false)
        val last = LocationFix(LatLng(37.15, -1.89), 12f, null, null, 1_000L)

        val vm = viewModel(lastKnown = last)
        vm.onEvent(ExploreEvent.PermissionResult(true)) // lo que manda la pantalla al entrar con el permiso concedido
        val state = vm.state.value

        assertTrue(state.locationOff)
        assertEquals(last.position, state.initialCamera)
        assertEquals(EXPLORE_ZOOM, state.initialZoom)
    }

    @Test
    fun sin_permiso_la_pildora_espera_a_la_respuesta_del_dialogo() {
        system(permission = false, locationOn = true)
        val vm = viewModel()

        assertFalse(vm.state.value.locationOff, "no se enseña debajo del diálogo del permiso")
        assertEquals(FALLBACK_CAMERA, vm.state.value.initialCamera) // tampoco el mundo mientras tanto

        vm.onEvent(ExploreEvent.PermissionResult(false))

        assertTrue(vm.state.value.locationOff)
        assertFalse(vm.state.value.systemLocationOff) // la píldora abrirá los ajustes de la app, no los de ubicación
    }

    @Test
    fun con_todo_activado_no_hay_pildora() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.PermissionResult(true))

        assertFalse(vm.state.value.locationOff)
    }

    // ---- G.7 (plan-guardados.md §2.7, reparto del coordinador): pulsación larga y marcadores propios ----------

    @Test
    fun pulsacion_larga_abre_la_hoja_al_momento_y_resuelve_el_nombre_legible_despues() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        val point = LatLng(37.15240, -1.89450)

        vm.onEvent(ExploreEvent.LongPressed(point))
        val selection = vm.state.value.selection as ExploreSelection.PuntoMarcado

        assertEquals(point, selection.point)
        assertFalse(selection.loadingAddress, "con el resolver ya contestado (fake sin red) no debe quedarse cargando")
        assertEquals("37,15240, −1,89450", selection.address) // ResolvePlaceNameUseCase cae a coordenadas sin POI/dirección
    }

    @Test
    fun poner_marcador_abre_el_editor_con_punto_preseleccionado_y_sin_nombre() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.LongPressed(LatLng(1.0, 2.0)))

        vm.onEvent(ExploreEvent.PutMarkerClicked)
        val editor = vm.state.value.selection as ExploreSelection.EditorMarcador

        assertEquals(null, editor.markerId, "todavía no existe: un toque en «Guardar» basta")
        assertEquals(MarkerIcon.PUNTO, editor.icon)
        assertEquals("", editor.name)
    }

    @Test
    fun guardar_el_editor_crea_el_marcador_lo_selecciona_y_lo_deja_visible_en_el_mapa() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.LongPressed(LatLng(1.0, 2.0)))
        vm.onEvent(ExploreEvent.PutMarkerClicked)
        vm.onEvent(ExploreEvent.MarkerIconPicked(MarkerIcon.CORAZON))
        vm.onEvent(ExploreEvent.MarkerNameChanged("Casa de Juan"))

        vm.onEvent(ExploreEvent.MarkerSaveClicked)
        val state = vm.state.value
        val selection = state.selection as ExploreSelection.Marcador

        assertEquals("Casa de Juan", selection.name)
        assertEquals(MarkerIcon.CORAZON, selection.icon)
        assertEquals(1, state.userMarkers.size)
        assertTrue(state.userMarkers.single().selected)
        assertEquals(selection.markerId, state.userMarkers.single().id)
    }

    @Test
    fun editar_un_marcador_recupera_sus_datos_en_el_editor() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.LongPressed(LatLng(1.0, 2.0)))
        vm.onEvent(ExploreEvent.PutMarkerClicked)
        vm.onEvent(ExploreEvent.MarkerNameChanged("Café Plaza"))
        vm.onEvent(ExploreEvent.MarkerSaveClicked)
        val markerId = (vm.state.value.selection as ExploreSelection.Marcador).markerId

        vm.onEvent(ExploreEvent.MarkerEditClicked)
        val editor = vm.state.value.selection as ExploreSelection.EditorMarcador

        assertEquals(markerId, editor.markerId)
        assertEquals("Café Plaza", editor.name)
    }

    @Test
    fun borrar_un_marcador_lo_quita_al_momento_y_deshacer_lo_restaura() {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.LongPressed(LatLng(1.0, 2.0)))
        vm.onEvent(ExploreEvent.PutMarkerClicked)
        vm.onEvent(ExploreEvent.MarkerSaveClicked)
        assertEquals(1, vm.state.value.userMarkers.size)

        vm.onEvent(ExploreEvent.MarkerDeleteClicked)
        assertEquals(null, vm.state.value.selection, "la hoja se cierra al borrar, sin diálogo")
        assertTrue(vm.state.value.userMarkers.isEmpty())
        assertTrue(vm.state.value.undo != null, "píldora «Marcador borrado · DESHACER»")

        vm.onEvent(ExploreEvent.UndoClicked)
        assertEquals(1, vm.state.value.userMarkers.size)
        assertEquals(null, vm.state.value.undo)
    }

    @Test
    fun como_llegar_desde_un_marcador_usa_su_placeId_mk() = kotlinx.coroutines.test.runTest {
        system(permission = true, locationOn = true)
        val vm = viewModel()
        vm.onEvent(ExploreEvent.LongPressed(LatLng(1.0, 2.0)))
        vm.onEvent(ExploreEvent.PutMarkerClicked)
        vm.onEvent(ExploreEvent.MarkerSaveClicked)
        val markerId = (vm.state.value.selection as ExploreSelection.Marcador).markerId

        vm.onEvent(ExploreEvent.DirectionsClicked)
        val effect = vm.effects.first() as ExploreEffect.OpenPlanner

        assertEquals("mk:$markerId", effect.dest.destPlaceId)
        assertEquals(null, vm.state.value.selection, "la hoja se cierra al pedir «Cómo llegar»")
    }

    // ---- D-46 (plan-guardados.md §2.7): POI/Buscar/guardado abren la ficha de lugar o van al planificador -------

    private val cafePlaza = Place(
        id = "osm:N100",
        name = "Café Plaza",
        position = LatLng(37.15300, -1.89400),
        kind = PlaceKind.POI,
        locality = "Olmar",
    )

    @Test
    fun poi_tocado_con_openPlaceSheet_activado_abre_la_ficha_con_el_place_en_la_cache() = runTest {
        system(permission = true, locationOn = true)
        val cache = InMemoryPlaceCache()
        val vm = viewModel(placeCache = cache, preferences = FakeAppPreferences(openSheet = true))
        val poi = MapPoi(name = "Fuente morisca", position = LatLng(1.0, 2.0), osmClass = "amenity", osmSubclass = "fountain", category = PoiCategory.OTRO)

        vm.onEvent(ExploreEvent.PoiClicked(poi))

        val selection = vm.state.value.selection as ExploreSelection.Lugar
        assertEquals(poi.position, selection.position)
        val cached = cache.get(selection.placeId)
        assertEquals("Fuente morisca", cached?.name)
    }

    @Test
    fun poi_tocado_con_openPlaceSheet_desactivado_va_directo_al_planificador() = runTest {
        system(permission = true, locationOn = true)
        val vm = viewModel(preferences = FakeAppPreferences(openSheet = false))
        val poi = MapPoi(name = "Fuente morisca", position = LatLng(1.0, 2.0), osmClass = "amenity", osmSubclass = "fountain", category = null)

        vm.onEvent(ExploreEvent.PoiClicked(poi))

        val effect = vm.effects.first() as ExploreEffect.OpenPlanner
        assertEquals("Fuente morisca", effect.dest.destName)
        assertEquals(null, vm.state.value.selection, "sin ficha: no se abre ninguna hoja")
    }

    @Test
    fun resultado_de_buscar_con_openPlaceSheet_activado_abre_la_ficha() = runTest {
        system(permission = true, locationOn = true)
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, preferences = FakeAppPreferences(openSheet = true))

        vm.onEvent(ExploreEvent.PlacePicked(cafePlaza.id))

        val selection = vm.state.value.selection as ExploreSelection.Lugar
        assertEquals(cafePlaza.id, selection.placeId)
    }

    @Test
    fun resultado_de_buscar_con_openPlaceSheet_desactivado_va_directo_al_planificador() = runTest {
        system(permission = true, locationOn = true)
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, preferences = FakeAppPreferences(openSheet = false))

        vm.onEvent(ExploreEvent.PlacePicked(cafePlaza.id))

        val effect = vm.effects.first() as ExploreEffect.OpenPlanner
        assertEquals(cafePlaza.id, effect.dest.destPlaceId)
        assertEquals(null, vm.state.value.selection)
    }

    @Test
    fun un_favorito_guardado_aparece_en_savedPins() = runTest {
        system(permission = true, locationOn = true)
        val saved = FakeSavedPlacesRepository(listOf(SavedPlace(cafePlaza, setOf(1L), null, null, 0L)))
        val vm = viewModel(savedPlaces = saved)

        val pin = vm.state.value.savedPins.single()
        assertEquals(cafePlaza.id, pin.placeId)
        assertEquals(SavedPinKind.FAVORITO, pin.kind)
    }

    @Test
    fun casa_guardada_aparece_en_savedPins_con_su_icono() = runTest {
        system(permission = true, locationOn = true)
        val casa = SavedPlace(cafePlaza, setOf(1L), SpecialPlace.CASA, null, 0L)
        val vm = viewModel(savedPlaces = FakeSavedPlacesRepository(listOf(casa)))

        assertEquals(SavedPinKind.CASA, vm.state.value.savedPins.single().kind)
    }

    @Test
    fun tocar_un_guardado_en_el_mapa_abre_su_ficha_con_openPlaceSheet_activado() = runTest {
        system(permission = true, locationOn = true)
        val saved = FakeSavedPlacesRepository(listOf(SavedPlace(cafePlaza, setOf(1L), null, null, 0L)))
        val vm = viewModel(savedPlaces = saved, preferences = FakeAppPreferences(openSheet = true))

        vm.onEvent(ExploreEvent.SavedPinClicked(cafePlaza.id))

        val selection = vm.state.value.selection as ExploreSelection.Lugar
        assertEquals(cafePlaza.id, selection.placeId)
    }

    @Test
    fun la_ficha_pide_ir_al_planificador_y_se_cierra() = runTest {
        system(permission = true, locationOn = true)
        val cache = InMemoryPlaceCache().apply { put(cafePlaza) }
        val vm = viewModel(placeCache = cache, preferences = FakeAppPreferences(openSheet = true))
        vm.onEvent(ExploreEvent.PlacePicked(cafePlaza.id))
        assertTrue(vm.state.value.selection is ExploreSelection.Lugar)

        val dest = com.nothingmaps.core.nav.PlannerDest(destPlaceId = cafePlaza.id, destName = cafePlaza.name)
        vm.onEvent(ExploreEvent.PlaceSheetDirections(dest))

        val effect = vm.effects.first() as ExploreEffect.OpenPlanner
        assertEquals(dest, effect.dest)
        assertNull(vm.state.value.selection)
    }

    private class FakeAppPreferences(openSheet: Boolean = true) : AppPreferences {
        private val open = MutableStateFlow(openSheet)
        override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
        override val units: Flow<Units> = flowOf(Units.KM)
        override val houseNumbers: Flow<Boolean> = flowOf(true)
        override val openPlaceSheet: Flow<Boolean> = open
        override suspend fun setOpenPlaceSheet(enabled: Boolean) { open.value = enabled }
        override fun fontPath(role: FontRole): Flow<String?> = flowOf(null)
        override suspend fun setFontPath(role: FontRole, path: String?) = Unit
    }

    /** Guardados en memoria: solo lo que `ExploreViewModel` usa (`allSaved`, `get`). */
    private class FakeSavedPlacesRepository(places: List<SavedPlace>) : SavedPlacesRepository {
        private val all = MutableStateFlow(places)
        override val isAvailable = true
        override fun quickAccess(): Flow<List<QuickAccessPlace>> = flowOf(emptyList())
        override fun home(): Flow<QuickAccessPlace?> = flowOf(null)
        override fun savedIds(): Flow<Set<String>> = all.map { l -> l.map { it.place.id }.toSet() }
        override fun searchLocal(query: String): Flow<List<SearchResult>> = flowOf(emptyList())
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

    private class FakeLocationProvider(private val last: LocationFix?) : LocationProvider {
        override fun fixes(intervalMs: Long): Flow<LocationFix> = emptyFlow()
        override fun compassHeading(): Flow<Float> = emptyFlow()
        override suspend fun lastKnown(): LocationFix? = last
        override fun hasPermission(): Boolean = true
    }

    /** En memoria (sin Room): guarda de verdad, para poder probar el CRUD de marcadores del VM (G.7). Un id
     *  correlativo basta; el test no depende de UUIDs reales. */
    private class FakeUserMarkersRepository : UserMarkersRepository {
        override val isAvailable = true
        private val state = kotlinx.coroutines.flow.MutableStateFlow<List<UserMarker>>(emptyList())
        private var nextId = 0

        override fun markers(): Flow<List<UserMarker>> = state
        override fun search(query: String): Flow<List<UserMarker>> = state
        override suspend fun get(id: String): UserMarker? = state.value.firstOrNull { it.id == id }

        override suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker {
            val marker = UserMarker(id = "m${nextId++}", position = position, icon = icon, name = name, address = address, createdAtMs = 0L, updatedAtMs = 0L)
            state.value = state.value + marker
            return marker
        }

        override suspend fun update(id: String, icon: MarkerIcon, name: String?) {
            state.value = state.value.map { if (it.id == id) it.copy(icon = icon, name = name) else it }
        }

        override suspend fun delete(id: String): UserMarker? {
            val marker = get(id) ?: return null
            state.value = state.value.filterNot { it.id == id }
            return marker
        }

        override suspend fun restore(marker: UserMarker) {
            state.value = state.value + marker
        }
    }

    private class FakeGeocoderRepository : GeocoderRepository {
        override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> = Result.success(emptyList())
        override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int): Result<List<SearchResult>> =
            Result.success(emptyList())
        override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(null)
    }
}
