package com.nothingmaps.feature.auto.search

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.RecentItem
import com.nothingmaps.core.model.RecentsRepository
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.feature.auto.common.CarError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** De dónde sale una fila: el icono y la sección de la tarjeta de Buscar. */
enum class CarRowKind { CASA, TRABAJO, GUARDADO, RECIENTE, RESULTADO }

/** Fila de Buscar (plan-auto.md §2.5): «Toledo» / «72 km · Toledo»; [distance] aparte para la tarjeta propia. */
data class CarSearchRow(
    val placeId: String,
    val title: String,
    val subtitle: String,
    val position: LatLng,
    val kind: CarRowKind = CarRowKind.RESULTADO,
    val distance: String? = null,
)

data class CarSearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    /** Resultados de Photon de lo escrito. */
    val rows: List<CarSearchRow> = emptyList(),
    /** Guardados que coinciden con lo escrito (como el móvil, G.9: primero y como mucho 3). */
    val saved: List<CarSearchRow> = emptyList(),
    /** Sin búsqueda: Casa, Trabajo, guardados (Favoritos) y recientes; lo primero que se ve al abrir Buscar. */
    val shortcuts: List<CarSearchRow> = emptyList(),
    val error: CarError? = null,
)

sealed interface CarSearchEvent {
    data class QueryChanged(val query: String) : CarSearchEvent
    data class Submitted(val query: String) : CarSearchEvent
    data class Picked(val placeId: String) : CarSearchEvent
}

sealed interface CarSearchEffect {
    data class OpenPreview(val placeId: String, val name: String, val lat: Double, val lon: Double) : CarSearchEffect
}

/**
 * «ViewModel» de Buscar (plan-auto.md §2.5; Kotlin puro + `StateFlow`, sin `androidx.car.app`, testable en JVM):
 * debounce 250 ms desde 2 letras, como el móvil (`feature-search/search/SearchViewModel.kt`). [maxRows] es el límite
 * de filas de resultados. Sin nada escrito enseña los accesos del móvil ([CarSearchUiState.shortcuts]: Casa, Trabajo,
 * Favoritos y recientes, petición del cliente 8-oct); con algo escrito, los guardados que coinciden van primero.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class CarSearchPresenter(
    private val geocoder: GeocoderRepository,
    private val location: LocationProvider,
    private val placeCache: PlaceCache,
    private val scope: CoroutineScope,
    private val maxRows: Int = DEFAULT_MAX_ROWS,
    private val format: FormatUseCase = FormatUseCase(),
    private val debounceMs: Long = DEBOUNCE_MS,
    /** Casa, Trabajo y Favoritos (null en los tests que no los usan). */
    private val savedPlaces: SavedPlacesRepository? = null,
    private val recents: RecentsRepository? = null,
) {
    private val _state = MutableStateFlow(CarSearchUiState())
    val state: StateFlow<CarSearchUiState> = _state.asStateFlow()

    private val _effects = Channel<CarSearchEffect>(Channel.BUFFERED)
    val effects: Flow<CarSearchEffect> = _effects.receiveAsFlow()

    private val queryFlow = MutableStateFlow("")
    private val resultsByPlaceId = mutableMapOf<String, Place>()

    init {
        val saved = savedPlaces
        if (saved != null) {
            scope.launch {
                combine(
                    saved.special(),
                    saved.places(SavedListIds.FAVORITOS),
                    recents?.recents() ?: flowOf(emptyList()),
                ) { special, favorites, recent -> Triple(special, favorites, recent) }
                    .collectLatest { (special, favorites, recent) ->
                        val near = runCatching { location.lastKnown()?.position }.getOrNull()
                        _state.update { it.copy(shortcuts = shortcuts(special, favorites, recent, near)) }
                    }
            }
        }
        scope.launch {
            queryFlow.debounce(debounceMs).collectLatest { q ->
                if (q.trim().length < MIN_QUERY_LENGTH) {
                    _state.update { it.copy(loading = false, rows = emptyList(), saved = emptyList(), error = null) }
                } else {
                    runQuery(q)
                }
            }
        }
    }

    fun onEvent(event: CarSearchEvent) {
        when (event) {
            is CarSearchEvent.QueryChanged -> {
                val short = event.query.trim().length < MIN_QUERY_LENGTH
                _state.update {
                    it.copy(
                        query = event.query,
                        rows = if (short) emptyList() else it.rows,
                        saved = if (short) emptyList() else it.saved,
                        error = if (short) null else it.error,
                    )
                }
                queryFlow.value = event.query
            }
            is CarSearchEvent.Submitted -> scope.launch { runQuery(event.query) }
            is CarSearchEvent.Picked -> pick(event.placeId)
        }
    }

    private suspend fun runQuery(q: String) {
        _state.update { it.copy(query = q, loading = true, error = null) }
        val near = runCatching { location.lastKnown()?.position }.getOrNull()
        val savedMatches = runCatching { savedPlaces?.searchLocal(q)?.first() }.getOrNull().orEmpty()
            .take(MAX_SAVED_MATCHES)
            .map { r ->
                resultsByPlaceId[r.place.id] = r.place
                toRow(r.place, near, CarRowKind.GUARDADO)
            }
        // En el coche manda la cercanía: Photon ordena por relevancia («lidl» daba primero Salobreña a 127 km, DHU 8-oct),
        // así que se piden más candidatos y se ordenan por distancia (los que no la traen, al final en su orden).
        geocoder.search(q, near, limit = maxOf(maxRows, CANDIDATES))
            .onSuccess { results ->
                results.forEach { resultsByPlaceId[it.place.id] = it.place }
                val savedIds = savedMatches.map { it.placeId }.toSet()
                val rows = results.filter { it.place.id !in savedIds }
                    .sortedBy { it.distanceM ?: Double.MAX_VALUE }.take(maxRows).map(::toRow)
                val empty = rows.isEmpty() && savedMatches.isEmpty()
                _state.update {
                    it.copy(
                        loading = false,
                        rows = rows,
                        saved = savedMatches,
                        error = if (empty) CarError.SIN_RESULTADOS else null,
                    )
                }
            }
            .onFailure {
                // Sin red, los guardados que coinciden siguen valiendo.
                _state.update {
                    it.copy(
                        loading = false,
                        rows = emptyList(),
                        saved = savedMatches,
                        error = if (savedMatches.isEmpty()) CarError.SIN_CONEXION else null,
                    )
                }
            }
    }

    private fun toRow(r: SearchResult): CarSearchRow {
        val distance = r.distanceM?.let { format.distance(it) }
        val subtitle = listOfNotNull(distance, r.place.locality ?: r.place.categoryLabel).joinToString(" · ")
        return CarSearchRow(
            placeId = r.place.id,
            title = r.place.name,
            subtitle = subtitle,
            position = r.place.position,
            distance = distance,
        )
    }

    /** Casa y Trabajo (si están puestos), hasta [MAX_FAVORITES] favoritos y [MAX_RECENTS] recientes, sin repetir lugar. */
    private fun shortcuts(
        special: Map<SpecialPlace, SavedPlace>,
        favorites: List<SavedPlace>,
        recent: List<RecentItem>,
        near: LatLng?,
    ): List<CarSearchRow> {
        val rows = mutableListOf<CarSearchRow>()
        val seen = mutableSetOf<String>()
        fun add(place: Place, kind: CarRowKind, title: String = place.name) {
            if (!seen.add(place.id)) return
            resultsByPlaceId[place.id] = place
            rows += toRow(place, near, kind).copy(title = title)
        }
        special[SpecialPlace.CASA]?.let { add(it.place, CarRowKind.CASA, CASA) }
        special[SpecialPlace.TRABAJO]?.let { add(it.place, CarRowKind.TRABAJO, TRABAJO) }
        favorites.take(MAX_FAVORITES).forEach { add(it.place, CarRowKind.GUARDADO) }
        recent.filterIsInstance<RecentItem.Lugar>().take(MAX_RECENTS).forEach { add(it.place, CarRowKind.RECIENTE) }
        return rows
    }

    private fun toRow(place: Place, near: LatLng?, kind: CarRowKind): CarSearchRow {
        val distance = near?.let { format.distance(haversineM(it, place.position)) }
        val subtitle = (place.address ?: place.locality ?: place.categoryLabel).orEmpty()
        return CarSearchRow(
            placeId = place.id,
            title = place.name,
            subtitle = subtitle,
            position = place.position,
            kind = kind,
            distance = distance,
        )
    }

    private fun pick(placeId: String) {
        val place = resultsByPlaceId[placeId] ?: return
        placeCache.put(place)
        _effects.trySend(CarSearchEffect.OpenPreview(placeId, place.name, place.position.lat, place.position.lon))
    }

    private companion object {
        const val MIN_QUERY_LENGTH = 2
        const val DEFAULT_MAX_ROWS = 6
        const val DEBOUNCE_MS = 250L
        const val CANDIDATES = 15
        const val MAX_SAVED_MATCHES = 3
        const val MAX_FAVORITES = 3
        const val MAX_RECENTS = 6
        val CASA: String get() = tr(es = "Casa", en = "Home", pt = "Casa")
        val TRABAJO: String get() = tr(es = "Trabajo", en = "Work", pt = "Trabalho")
    }
}

/** Distancia en línea recta (m) para la columna de distancia de guardados y recientes. */
private fun haversineM(a: LatLng, b: LatLng): Double {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = Math.sin(dLat / 2).let { it * it } + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2).let { it * it }
    return 2 * 6_371_000.0 * Math.asin(Math.sqrt(h))
}
