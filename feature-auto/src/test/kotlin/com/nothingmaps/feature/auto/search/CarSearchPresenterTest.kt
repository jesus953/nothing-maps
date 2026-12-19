package com.nothingmaps.feature.auto.search

import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SearchSource
import com.nothingmaps.feature.auto.common.CarError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

private class FakeLocation(private val last: LocationFix? = null) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = emptyFlow()
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = last
    override fun hasPermission(): Boolean = true
}

private class FakeGeocoder(var results: List<SearchResult> = emptyList(), var fail: Boolean = false) : GeocoderRepository {
    val queries = mutableListOf<String>()
    override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> {
        queries += query
        return if (fail) Result.failure(RuntimeException("sin red")) else Result.success(results.take(limit))
    }
    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int) = Result.success(emptyList<SearchResult>())
    override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(null)
}

private class FakePlaceCache : PlaceCache {
    val puts = mutableListOf<Place>()
    override fun put(place: Place) { puts += place }
    override fun get(id: String): Place? = puts.firstOrNull { it.id == id }
}

private fun place(id: String, name: String, lat: Double = 37.0, lon: Double = -1.8) =
    Place(id = id, name = name, position = LatLng(lat, lon), kind = PlaceKind.POI)

/** plan-auto.md §2.5/§5.2/§5.3 «Buscar»: debounce 250 ms, mín. 2 letras, límite de filas, errores. JVM puro. */
class CarSearchPresenterTest {

    @Test
    fun menos_de_2_letras_no_busca() = runTest {
        val geocoder = FakeGeocoder(listOf(SearchResult(place("1", "Nira"), 100.0, SearchSource.REMOTO)))
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("v"))
        advanceTimeBy(1_000)
        assertTrue(geocoder.queries.isEmpty())
        assertTrue(presenter.state.value.rows.isEmpty())
    }

    @Test
    fun espera_250_ms_antes_de_buscar() = runTest {
        val geocoder = FakeGeocoder(listOf(SearchResult(place("1", "Nira"), 100.0, SearchSource.REMOTO)))
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("ve"))
        advanceTimeBy(100)
        assertTrue(geocoder.queries.isEmpty(), "no debe buscar antes de los 250 ms")
        advanceTimeBy(200)
        assertEquals(listOf("ve"), geocoder.queries)
    }

    @Test
    fun solo_la_ultima_query_dentro_del_debounce_llega_a_buscar() = runTest {
        val geocoder = FakeGeocoder(listOf(SearchResult(place("1", "Nira"), 100.0, SearchSource.REMOTO)))
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("ve"))
        advanceTimeBy(100)
        presenter.onEvent(CarSearchEvent.QueryChanged("ver"))
        advanceTimeBy(300)
        assertEquals(listOf("ver"), geocoder.queries)
    }

    @Test
    fun limite_de_filas_del_ConstraintManager() = runTest {
        val results = (1..10).map { SearchResult(place("$it", "Lugar $it"), it.toDouble(), SearchSource.REMOTO) }
        val geocoder = FakeGeocoder(results)
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope, maxRows = 4)
        presenter.onEvent(CarSearchEvent.QueryChanged("lugar"))
        advanceTimeBy(300)
        assertEquals(4, presenter.state.value.rows.size)
    }

    @Test
    fun ordena_por_cercania() = runTest {
        // Photon da primero el de Salobreña (127 km): en el coche manda el más cercano.
        val results = listOf(
            SearchResult(place("s", "Lidl Salobreña"), 127_000.0, SearchSource.REMOTO),
            SearchResult(place("a", "Lidl Albox"), 21_000.0, SearchSource.REMOTO),
            SearchResult(place("x", "Lidl sin distancia"), null, SearchSource.REMOTO),
            SearchResult(place("v", "Lidl Nira"), 9_000.0, SearchSource.REMOTO),
        )
        val presenter = CarSearchPresenter(FakeGeocoder(results), FakeLocation(), FakePlaceCache(), backgroundScope, maxRows = 3)
        presenter.onEvent(CarSearchEvent.QueryChanged("lidl"))
        advanceTimeBy(300)
        assertEquals(listOf("v", "a", "s"), presenter.state.value.rows.map { it.placeId })
    }

    @Test
    fun sin_resultados() = runTest {
        val geocoder = FakeGeocoder(emptyList())
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("xyzxyz"))
        advanceTimeBy(300)
        assertEquals(CarError.SIN_RESULTADOS, presenter.state.value.error)
        assertTrue(presenter.state.value.rows.isEmpty())
    }

    @Test
    fun sin_conexion() = runTest {
        val geocoder = FakeGeocoder(fail = true)
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("nira"))
        advanceTimeBy(300)
        assertEquals(CarError.SIN_CONEXION, presenter.state.value.error)
    }

    @Test
    fun elegir_una_fila_mete_el_lugar_en_la_cache_y_abre_la_vista_previa() = runTest {
        val nira = place("osm:1", "Nira", lat = 37.25, lon = -1.86)
        val geocoder = FakeGeocoder(listOf(SearchResult(nira, 100.0, SearchSource.REMOTO)))
        val cache = FakePlaceCache()
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), cache, backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("nira"))
        advanceTimeBy(300)
        presenter.onEvent(CarSearchEvent.Picked("osm:1"))
        assertEquals(listOf(nira), cache.puts)
        // El efecto ya está en el canal (BUFFERED): basta con leerlo.
        val effect = presenter.effects.first()
        check(effect is CarSearchEffect.OpenPreview)
        assertEquals("osm:1", effect.placeId)
        assertEquals("Nira", effect.name)
        assertEquals(37.25, effect.lat)
        assertEquals(-1.86, effect.lon)
    }

    @Test
    fun borrar_hasta_menos_de_2_letras_limpia_las_filas() = runTest {
        val geocoder = FakeGeocoder(listOf(SearchResult(place("1", "Nira"), 100.0, SearchSource.REMOTO)))
        val presenter = CarSearchPresenter(geocoder, FakeLocation(), FakePlaceCache(), backgroundScope)
        presenter.onEvent(CarSearchEvent.QueryChanged("nira"))
        advanceTimeBy(300)
        assertTrue(presenter.state.value.rows.isNotEmpty())
        presenter.onEvent(CarSearchEvent.QueryChanged("v"))
        assertTrue(presenter.state.value.rows.isEmpty())
        assertNull(presenter.state.value.error)
    }
}
