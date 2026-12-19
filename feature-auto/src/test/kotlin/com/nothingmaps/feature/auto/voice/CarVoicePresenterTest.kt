package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SearchSource
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.Units
import com.nothingmaps.feature.auto.common.CarError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** Como [CarAudioRecordVoiceCapture.begin], [start] pone el estado en «escuchando» (si no, el que quedara de la
 *  vez anterior seguiría ahí para el siguiente collector, p. ej. tras un [CarVoiceEvent.Retry]). */
private class FakeCapture : CarVoiceCapture {
    private val _state = MutableStateFlow<CarVoiceCaptureState>(CarVoiceCaptureState.Idle)
    override val state: StateFlow<CarVoiceCaptureState> = _state.asStateFlow()
    var starts = 0
        private set
    fun emit(st: CarVoiceCaptureState) { _state.value = st }
    override fun start() { starts++; _state.value = CarVoiceCaptureState.Listening() }
    override fun stop() = Unit
}

private class FakeLocation(private val fix: LocationFix? = LocationFix(LatLng(37.0, -1.8), 5f, null, null, 0L)) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = emptyFlow()
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = fix
    override fun hasPermission(): Boolean = true
}

private class FakeGeocoder(
    var byText: Result<List<SearchResult>> = Result.success(emptyList()),
    var byCategory: Result<List<SearchResult>> = Result.success(emptyList()),
) : GeocoderRepository {
    val textQueries = mutableListOf<String>()
    val categoryQueries = mutableListOf<SearchCategory>()
    override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> {
        textQueries += query
        return byText
    }
    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int): Result<List<SearchResult>> {
        categoryQueries += category
        return byCategory
    }
    override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(null)
}

private class FakePlaceCache : PlaceCache {
    val puts = mutableListOf<Place>()
    override fun put(place: Place) { puts += place }
    override fun get(id: String): Place? = puts.firstOrNull { it.id == id }
}

private class FakePreferences(autoGo: Boolean = true) : AppPreferences {
    override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
    override val units: Flow<Units> = flowOf(Units.KM)
    override val houseNumbers: Flow<Boolean> = flowOf(false)
    override val openPlaceSheet: Flow<Boolean> = flowOf(true)
    override suspend fun setOpenPlaceSheet(enabled: Boolean) = Unit
    override val voiceAutoGo: Flow<Boolean> = flowOf(autoGo)
    override fun fontPath(role: FontRole): Flow<String?> = flowOf(null)
    override suspend fun setFontPath(role: FontRole, path: String?) = Unit
}

private fun place(id: String, name: String, category: String? = null, locality: String? = null, lat: Double = 37.0, lon: Double = -1.8) =
    Place(id = id, name = name, position = LatLng(lat, lon), kind = PlaceKind.POI, categoryLabel = category, locality = locality)

/**
 * plan-radares-voz.md §6.2, boceto F10-D: categoría vs. texto libre, «más indicada», `voiceAutoGo`, errores. JVM
 * puro. El presentador escucha [CarVoiceCapture.state] mientras vive la pantalla (no termina solo): se construye con
 * un [CoroutineScope] propio en [UnconfinedTestDispatcher] (como `SearchViewModelTest`), que reacciona a cada
 * `emit` en el momento; `runTest` no exige que ese trabajo termine porque no es su propio `backgroundScope`.
 */
class CarVoicePresenterTest {

    private fun scope(testScheduler: TestCoroutineScheduler): CoroutineScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

    @Test
    fun empieza_escuchando_y_arranca_la_captura() = runTest {
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, FakeGeocoder(), FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        assertEquals(1, capture.starts)
        assertTrue(presenter.state.value is CarVoiceUiState.Listening)
    }

    @Test
    fun el_texto_parcial_se_refleja_en_el_estado() = runTest {
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, FakeGeocoder(), FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Listening("gasolinera suima"))
        val st = presenter.state.value
        check(st is CarVoiceUiState.Listening)
        assertEquals("gasolinera suima", st.partialText)
    }

    @Test
    fun categoria_busca_por_cercania_y_con_autoGo_va_directa_a_la_vista_previa() = runTest {
        val suimasa = place("osm:1", "SUIMASA", category = "Gasolinera", locality = "Purchena")
        val geocoder = FakeGeocoder(byCategory = Result.success(listOf(SearchResult(suimasa, 2_400.0, SearchSource.REMOTO))))
        val cache = FakePlaceCache()
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), cache, FakePreferences(autoGo = true), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("gasolinera más cercana"))
        assertEquals(listOf(SearchCategory.GASOLINA), geocoder.categoryQueries)
        assertEquals(listOf(suimasa), cache.puts)
        val effect = presenter.effects.first()
        check(effect is CarVoiceEffect.OpenPreview)
        assertEquals("osm:1", effect.placeId)
    }

    @Test
    fun categoria_elige_la_mas_cercana_aunque_otra_se_llame_gasolinera() = runTest {
        // Coche real 8-oct: «gasolinera más cercana» llevaba a «Gasolinera Repsol» de Olmar teniendo Suimasa más cerca.
        val repsol = place("osm:1", "Gasolinera Repsol", category = "Gasolinera", locality = "Olmar")
        val suimasa = place("osm:2", "Suimasa", category = "Gasolinera", locality = "Olmar")
        val geocoder = FakeGeocoder(
            byCategory = Result.success(
                listOf(SearchResult(repsol, 2_900.0, SearchSource.REMOTO), SearchResult(suimasa, 900.0, SearchSource.REMOTO)),
            ),
        )
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), FakePlaceCache(), FakePreferences(autoGo = true), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("gasolinera más cercana"))
        val effect = presenter.effects.first()
        check(effect is CarVoiceEffect.OpenPreview)
        assertEquals("osm:2", effect.placeId)
    }

    @Test
    fun llevame_a_casa_va_a_casa_de_los_guardados_sin_buscar() = runTest {
        val casa = place("osm:9", "Casa")
        val saved = savedWith(mapOf(SpecialPlace.CASA to SavedPlace(casa, emptySet(), SpecialPlace.CASA, null, 0L)))
        val geocoder = FakeGeocoder()
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(
            capture, geocoder, FakeLocation(), FakePlaceCache(), FakePreferences(autoGo = true), scope(testScheduler),
            savedPlaces = saved,
        )
        capture.emit(CarVoiceCaptureState.Done("Llévame a casa"))
        val effect = presenter.effects.first()
        check(effect is CarVoiceEffect.OpenPreview)
        assertEquals("osm:9", effect.placeId)
        assertTrue(geocoder.textQueries.isEmpty() && geocoder.categoryQueries.isEmpty())
    }

    @Test
    fun texto_libre_sin_autoGo_muestra_la_lista_con_la_mas_indicada() = runTest {
        val a = place("osm:1", "Suimasa", category = "Gasolinera", locality = "Macael")
        val b = place("osm:2", "SUIMASA", category = "Gasolinera", locality = "Purchena")
        val geocoder = FakeGeocoder(
            byText = Result.success(listOf(SearchResult(a, 5_800.0, SearchSource.REMOTO), SearchResult(b, 2_400.0, SearchSource.REMOTO))),
        )
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), FakePlaceCache(), FakePreferences(autoGo = false), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("gasolinera suimasa"))
        val st = presenter.state.value
        check(st is CarVoiceUiState.Results)
        assertEquals("gasolinera suimasa", st.heard)
        assertEquals(2, st.rows.size)
        assertEquals(1, st.bestIndex) // la más cercana de las dos igual de bien llamadas
    }

    @Test
    fun elegir_una_fila_abre_la_vista_previa() = runTest {
        val a = place("osm:1", "Suimasa")
        val geocoder = FakeGeocoder(byText = Result.success(listOf(SearchResult(a, 1_000.0, SearchSource.REMOTO))))
        val cache = FakePlaceCache()
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), cache, FakePreferences(autoGo = false), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("suimasa"))
        presenter.onEvent(CarVoiceEvent.Picked("osm:1"))
        val effect = presenter.effects.first()
        check(effect is CarVoiceEffect.OpenPreview)
        assertEquals("osm:1", effect.placeId)
        assertEquals(listOf(a), cache.puts)
    }

    @Test
    fun sin_resultados() = runTest {
        val geocoder = FakeGeocoder(byText = Result.success(emptyList()))
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("algo rarisimo"))
        assertEquals(CarVoiceUiState.Error(CarError.SIN_RESULTADOS), presenter.state.value)
    }

    @Test
    fun no_se_ha_oido_nada() = runTest {
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, FakeGeocoder(), FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.NotHeard)
        assertEquals(CarVoiceUiState.Error(CarError.NO_OIDO), presenter.state.value)
    }

    @Test
    fun sin_conexion() = runTest {
        val geocoder = FakeGeocoder(byText = Result.failure(RuntimeException("sin red")))
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, geocoder, FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Done("nira"))
        assertEquals(CarVoiceUiState.Error(CarError.SIN_CONEXION), presenter.state.value)
    }

    @Test
    fun sin_microfono_propio_cierra_la_pantalla() = runTest {
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, FakeGeocoder(), FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.Unsupported)
        assertEquals(CarVoiceEffect.Close(CarVoiceCloseReason.UNSUPPORTED), presenter.effects.first())
    }

    @Test
    fun retry_vuelve_a_escuchar() = runTest {
        val capture = FakeCapture()
        val presenter = CarVoicePresenter(capture, FakeGeocoder(), FakeLocation(), FakePlaceCache(), FakePreferences(), scope(testScheduler))
        capture.emit(CarVoiceCaptureState.NotHeard)
        assertEquals(CarVoiceUiState.Error(CarError.NO_OIDO), presenter.state.value)
        presenter.onEvent(CarVoiceEvent.Retry)
        assertEquals(2, capture.starts)
        assertTrue(presenter.state.value is CarVoiceUiState.Listening)
    }
}

/** Solo `special()`: lo único que mira la voz del coche. */
private fun savedWith(special: Map<SpecialPlace, SavedPlace>): SavedPlacesRepository =
    java.lang.reflect.Proxy.newProxyInstance(
        SavedPlacesRepository::class.java.classLoader,
        arrayOf(SavedPlacesRepository::class.java),
    ) { _, method, _ -> if (method.name == "special") flowOf(special) else error("no usado: ${method.name}") } as SavedPlacesRepository
