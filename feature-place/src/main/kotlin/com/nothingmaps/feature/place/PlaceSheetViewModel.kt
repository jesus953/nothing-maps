package com.nothingmaps.feature.place

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.CoordsFormat
import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.domain.saved.SaveToListController
import com.nothingmaps.core.domain.saved.SaveToast
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceDetails
import com.nothingmaps.core.model.PlaceDetailsRepository
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.ui.model.UndoUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * VM de la ficha de lugar colapsada (G.7, plan-guardados.md §2.7, D-46; brief §9.3 recortado a la cabecera). Cada
 * `placeId` distinto es una instancia nueva (`hiltViewModel(key = placeId)` en [PlaceSheetRoute]): [load] se llama
 * una sola vez por instancia.
 */
@HiltViewModel
class PlaceSheetViewModel @Inject constructor(
    private val placeCache: InMemoryPlaceCache,
    private val savedPlaces: SavedPlacesRepository,
    private val locationProvider: LocationProvider,
    private val resolvePlaceName: ResolvePlaceNameUseCase,
    private val placeDetails: PlaceDetailsRepository,
) : ViewModel() {

    /** Reloj de «Abierto ahora»; los tests lo sustituyen por una hora fija. */
    internal var now: () -> LocalDateTime = { LocalDateTime.now() }
    private var details: PlaceDetails? = null

    private val format = FormatUseCase()
    private val saveController = SaveToListController(savedPlaces, viewModelScope)

    private val _state = MutableStateFlow(PlaceSheetUiState())
    val state: StateFlow<PlaceSheetUiState> = _state.asStateFlow()

    private val effectChannel = Channel<PlaceSheetEffect>(Channel.BUFFERED)
    val effects: Flow<PlaceSheetEffect> = effectChannel.receiveAsFlow()

    private var placeId: String? = null
    private var place: Place? = null
    private var toastJob: Job? = null

    init {
        viewModelScope.launch { saveController.state.collect { t -> _state.value = _state.value.copy(saveTargets = t) } }
        viewModelScope.launch { saveController.toast.collect(::onSaveToast) }
    }

    /** Carga el lugar de [InMemoryPlaceCache] (lo dejó quien abrió la ficha: Explorar o Buscar, D-46); sin él (caso
     *  raro: proceso recreado con solo el id) se reconstruye desde un id `geo:` y, sin nombre, [resolvePlaceName]. */
    fun load(placeId: String) {
        if (this.placeId == placeId) return
        this.placeId = placeId
        _state.value = PlaceSheetUiState(loading = true)
        viewModelScope.launch {
            val cached = placeCache.get(placeId) ?: placeFromGeoId(placeId)
            if (cached == null) {
                _state.value = PlaceSheetUiState(loading = false, canSave = false)
                return@launch
            }
            val resolved = if (cached.name.isBlank()) {
                val name = runCatching { resolvePlaceName(cached.position) }.getOrDefault(CoordsFormat.format(cached.position))
                cached.copy(name = name)
            } else {
                cached
            }
            place = resolved
            placeCache.put(resolved)
            _state.value = _state.value.copy(
                title = resolved.name,
                subtitle = subtitleFor(resolved),
                distance = distanceLabel(resolved.position),
                canSave = true,
                loading = false,
                info = PlaceInfoUi.from(resolved),
            )
            refreshSaved(resolved)
            loadDetails(resolved)
        }
    }

    /**
     * Enriquece la ficha con las etiquetas OSM del elemento (horario, teléfono, web, cocina, accesibilidad,
     * descripción…). La ficha ya está pintada con lo básico: si la red falla o el elemento no existe se queda así,
     * sin avisos (fallo silencioso).
     */
    private fun loadDetails(base: Place) {
        viewModelScope.launch {
            val result = runCatching { placeDetails.details(base) }.getOrNull()?.getOrNull() ?: return@launch
            if (place?.id != base.id) return@launch
            details = result
            // La categoría afinada («Peluquería», «Mezquita») y la dirección de OSM mejoran también lo que se guarda.
            val enriched = base.copy(
                categoryLabel = result.categoryLabel ?: base.categoryLabel,
                address = base.address ?: result.address,
            )
            place = enriched
            placeCache.put(enriched)
            _state.value = _state.value.copy(
                subtitle = subtitleFor(enriched),
                info = PlaceInfoUi.from(enriched, result, now()),
            )
        }
    }

    fun onEvent(event: PlaceSheetEvent) {
        when (event) {
            PlaceSheetEvent.Directions -> {
                val p = place ?: return
                emit(
                    PlaceSheetEffect.Directions(
                        PlannerDest(destPlaceId = p.id, destName = p.name, destLat = p.position.lat, destLon = p.position.lon),
                    ),
                )
            }
            PlaceSheetEvent.Share -> place?.let { emit(PlaceSheetEffect.ShareText(shareText(it))) }
            PlaceSheetEvent.PhoneClicked -> details?.phone?.let { emit(PlaceSheetEffect.Dial(it)) }
            PlaceSheetEvent.WebsiteClicked -> details?.website?.let { emit(PlaceSheetEffect.OpenUrl(it)) }
            PlaceSheetEvent.WikipediaClicked -> details?.wikipediaUrl?.let { emit(PlaceSheetEffect.OpenUrl(it)) }
            PlaceSheetEvent.StarClicked -> place?.let { saveController.quickToggle(it) }
            PlaceSheetEvent.ChangeListsClicked -> place?.let { saveController.open(it) }
            is PlaceSheetEvent.ListToggled -> saveController.toggleList(event.id)
            is PlaceSheetEvent.SpecialToggled -> saveController.toggleSpecial(event.kind)
            is PlaceSheetEvent.NewList -> event.name.trim().takeIf { it.isNotEmpty() }?.let { saveController.newList(it) }
            PlaceSheetEvent.ListsConfirmed -> saveController.confirm()
            PlaceSheetEvent.Dismiss -> {
                if (saveController.state.value != null) {
                    saveController.dismiss()
                } else {
                    emit(PlaceSheetEffect.Close)
                }
            }
        }
    }

    private fun onSaveToast(toast: SaveToast) {
        val ui = when (toast) {
            is SaveToast.GuardadoEn -> PlaceToastUi(
                UndoUi(message = "Guardado en ${toast.listName}", actionLabel = "CAMBIAR"),
                PlaceToastAction.CAMBIAR,
            )
            SaveToast.Quitado -> PlaceToastUi(
                UndoUi(message = "Quitado de Favoritos", actionLabel = "DESHACER"),
                PlaceToastAction.DESHACER,
            )
        }
        _state.value = _state.value.copy(toast = ui)
        place?.let { refreshSaved(it) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(TOAST_MS)
            _state.value = _state.value.copy(toast = null)
        }
    }

    private fun refreshSaved(place: Place) {
        if (!savedPlaces.isAvailable) return
        viewModelScope.launch {
            val saved = runCatching { savedPlaces.match(place) }.getOrNull() != null
            _state.value = _state.value.copy(isSaved = saved)
        }
    }

    private fun subtitleFor(place: Place): String? {
        val category = listOfNotNull(place.categoryLabel, place.locality).joinToString(" · ").ifEmpty { null }
        return category ?: place.address
    }

    private fun shareText(place: Place): String {
        val sb = StringBuilder(place.name)
        val detail = listOfNotNull(place.address, place.locality).joinToString(", ")
        if (detail.isNotEmpty()) sb.append('\n').append(detail)
        sb.append('\n').append('\n').append("geo:").append(place.position.lat).append(',').append(place.position.lon)
        return sb.toString()
    }

    private fun placeFromGeoId(id: String): Place? {
        if (!id.startsWith("geo:")) return null
        val parts = id.removePrefix("geo:").split(",")
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = parts.getOrNull(1)?.toDoubleOrNull() ?: return null
        return Place(id = id, name = "", position = LatLng(lat, lon), kind = PlaceKind.PUNTO_MARCADO)
    }

    /** Distancia desde la última posición conocida (§9.3: a la derecha del título); sin fix, la fila se omite (§14). */
    private suspend fun distanceLabel(point: LatLng): String? {
        val last: LocationFix? = runCatching { locationProvider.lastKnown() }.getOrNull()
        val from = last?.position ?: return null
        return format.distance(haversineM(from, point))
    }

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h.coerceAtMost(1.0)))
    }

    private fun emit(effect: PlaceSheetEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }

    private companion object {
        const val TOAST_MS = 4_000L
        const val EARTH_RADIUS_M = 6_371_000.0
    }
}
