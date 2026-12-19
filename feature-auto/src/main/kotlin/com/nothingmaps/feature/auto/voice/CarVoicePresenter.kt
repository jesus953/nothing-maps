package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.feature.auto.CarDestinationResolver
import com.nothingmaps.feature.auto.common.CarError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Fila de un resultado de voz (boceto F10-D): nombre, categoría · localidad y distancia para el `DistanceSpan`. */
data class CarVoiceResultRow(
    val placeId: String,
    val title: String,
    val categoryLabel: String?,
    val locality: String?,
    val position: LatLng,
    val distanceM: Double?,
)

sealed interface CarVoiceUiState {
    /** [partialText] en vivo mientras `SpeechRecognizer` manda `onPartialResults`. */
    data class Listening(val partialText: String = "") : CarVoiceUiState

    /** [heard] es el título de la lista («gasolinera suimasa», boceto D); [bestIndex] se pinta en rojo. */
    data class Results(val heard: String, val rows: List<CarVoiceResultRow>, val bestIndex: Int?) : CarVoiceUiState
    data class Error(val error: CarError) : CarVoiceUiState
}

sealed interface CarVoiceEvent {
    /** Micro de la tira de la lista: vuelve a escuchar. */
    data object Retry : CarVoiceEvent
    data class Picked(val placeId: String) : CarVoiceEvent
}

/** Por qué se cierra sola la pantalla sin que el conductor haya tocado nada (sin micro propio o sin permiso). */
enum class CarVoiceCloseReason { UNSUPPORTED, PERMISSION_DENIED }

sealed interface CarVoiceEffect {
    /** [autoStart]: viene de «Ir directo» (la vista previa cuenta 10 s y arranca sola, como el móvil). */
    data class OpenPreview(
        val placeId: String,
        val name: String,
        val lat: Double,
        val lon: Double,
        val autoStart: Boolean = false,
    ) : CarVoiceEffect
    data class Close(val reason: CarVoiceCloseReason) : CarVoiceEffect
}

/**
 * «ViewModel» de la búsqueda por voz del coche (plan-radares-voz.md §6.2, boceto F10-D; Kotlin puro + `StateFlow`,
 * testable en JVM con un [CarVoiceCapture] doble). Al oír algo, busca con [CarVoiceQuery] (categoría si lo dicho es
 * una, texto libre si no) y marca la más indicada con [CarVoicePick]; con `AppPreferences.voiceAutoGo` activado va
 * derecha a la vista previa con esa opción (como en el móvil, `SearchViewModel.onVoice`/`searchCategoryByVoice`), sin
 * la cuenta atrás de 10 s del móvil: la plantilla de lista del coche no la admite (plan-auto.md §6, riesgo "filas con
 * texto propio").
 */
class CarVoicePresenter(
    private val capture: CarVoiceCapture,
    private val geocoder: GeocoderRepository,
    private val location: LocationProvider,
    private val placeCache: PlaceCache,
    private val preferences: AppPreferences,
    private val scope: CoroutineScope,
    private val savedPlaces: SavedPlacesRepository? = null,
    private val maxRows: Int = DEFAULT_MAX_ROWS,
    private val format: FormatUseCase = FormatUseCase(),
) {
    private val _state = MutableStateFlow<CarVoiceUiState>(CarVoiceUiState.Listening())
    val state: StateFlow<CarVoiceUiState> = _state.asStateFlow()

    private val _effects = Channel<CarVoiceEffect>(Channel.BUFFERED)
    val effects: Flow<CarVoiceEffect> = _effects.receiveAsFlow()

    private val resultsByPlaceId = mutableMapOf<String, Place>()
    private var captureJob: Job? = null

    init {
        listen()
    }

    fun onEvent(event: CarVoiceEvent) {
        when (event) {
            CarVoiceEvent.Retry -> listen()
            is CarVoiceEvent.Picked -> openPreview(event.placeId)
        }
    }

    private fun listen() {
        _state.value = CarVoiceUiState.Listening()
        captureJob?.cancel()
        capture.start()
        captureJob = scope.launch {
            capture.state.collect { st ->
                when (st) {
                    is CarVoiceCaptureState.Listening -> _state.value = CarVoiceUiState.Listening(st.partialText)
                    is CarVoiceCaptureState.Done -> onHeard(st.text)
                    CarVoiceCaptureState.NotHeard -> _state.value = CarVoiceUiState.Error(CarError.NO_OIDO)
                    CarVoiceCaptureState.Unsupported ->
                        _effects.trySend(CarVoiceEffect.Close(CarVoiceCloseReason.UNSUPPORTED))
                    CarVoiceCaptureState.PermissionDenied ->
                        _effects.trySend(CarVoiceEffect.Close(CarVoiceCloseReason.PERMISSION_DENIED))
                    CarVoiceCaptureState.Idle -> Unit
                }
            }
        }
    }

    private fun onHeard(text: String) {
        val query = CarVoiceQuery.parse(text)
        scope.launch {
            CarDestinationResolver.special(savedPlaces, text)?.let { home ->
                resultsByPlaceId[home.id] = home
                val autoGo = runCatching { preferences.voiceAutoGo.first() }.getOrDefault(true)
                openPreview(home.id, autoStart = autoGo)
                return@launch
            }
            val near = runCatching { location.lastKnown()?.position }.getOrNull()
            val byCategory = query.category != null && near != null
            val outcome = if (byCategory) {
                geocoder.searchCategory(query.category!!, near!!, limit = maxRows)
            } else {
                geocoder.search(query.text, near, limit = maxRows)
            }
            outcome.onSuccess { results ->
                if (results.isEmpty()) {
                    _state.value = CarVoiceUiState.Error(CarError.SIN_RESULTADOS)
                    return@onSuccess
                }
                results.forEach { resultsByPlaceId[it.place.id] = it.place }
                val rows = results.take(maxRows).map {
                    CarVoiceResultRow(
                        placeId = it.place.id,
                        title = it.place.name,
                        categoryLabel = it.place.categoryLabel,
                        locality = it.place.locality,
                        position = it.place.position,
                        distanceM = it.distanceM,
                    )
                }
                val bestIndex = CarVoicePick.bestIndex(query.text, rows, byDistance = byCategory)
                val autoGo = runCatching { preferences.voiceAutoGo.first() }.getOrDefault(true)
                if (autoGo && bestIndex != null) {
                    openPreview(rows[bestIndex].placeId, autoStart = true)
                } else {
                    _state.value = CarVoiceUiState.Results(text, rows, bestIndex)
                }
            }.onFailure {
                _state.value = CarVoiceUiState.Error(CarError.SIN_CONEXION)
            }
        }
    }

    private fun openPreview(placeId: String, autoStart: Boolean = false) {
        val place = resultsByPlaceId[placeId] ?: return
        placeCache.put(place)
        _effects.trySend(CarVoiceEffect.OpenPreview(placeId, place.name, place.position.lat, place.position.lon, autoStart))
    }

    private companion object {
        const val DEFAULT_MAX_ROWS = 6
    }
}
