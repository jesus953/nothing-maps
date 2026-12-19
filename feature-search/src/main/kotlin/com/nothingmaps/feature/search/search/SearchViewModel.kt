package com.nothingmaps.feature.search.search

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.domain.saved.CoordsFormat
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.core.model.toPlace
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.SearchDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.ui.icons.MarkerIcons
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.search.R
import com.nothingmaps.feature.search.voice.VoiceCommand
import com.nothingmaps.feature.search.voice.VoicePick
import com.nothingmaps.feature.search.voice.VoiceReply
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * VM de Buscar (brief §9.2): debounce 250 ms desde 2 caracteres, sin recientes ni categorías hoy.
 *
 * G.9 (plan-guardados §2.7): primero los guardados ([SavedPlacesRepository.searchLocal]) y los marcadores propios
 * ([UserMarkersRepository.search]), como mucho 3, con estrella amarilla (o el icono de Casa/Trabajo) o el icono del
 * marcador; luego Photon sin repetir esos sitios. Los locales se pintan al momento, sin esperar a la red.
 *
 * Al elegir: DESTINO → vuelve a Explorar con el id (hoja del lugar, D-46) si el ajuste «Abrir ficha al tocar un
 * lugar» está activado, o directo al planificador si no; los demás propósitos (planificador, ELEGIR_CASA,
 * ELEGIR_TRABAJO) devuelven el id a quien abrió Buscar. El [Place] queda en [InMemoryPlaceCache] para que el
 * receptor lo resuelva por id (también los de guardados y marcadores).
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val geocoder: GeocoderRepository,
    private val placeCache: InMemoryPlaceCache,
    private val locationProvider: LocationProvider,
    private val savedPlaces: SavedPlacesRepository,
    private val userMarkers: UserMarkersRepository,
    private val preferences: AppPreferences,
    private val voiceReply: VoiceReply,
) : ViewModel() {

    private val format = FormatUseCase()
    private val dest: SearchDest = savedStateHandle.toRoute()

    private val _state = MutableStateFlow(SearchUiState(purpose = dest.purpose, voiceOnOpen = dest.voice))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private val effectChannel = Channel<SearchEffect>(Channel.BUFFERED)
    val effects: Flow<SearchEffect> = effectChannel.receiveAsFlow()

    private val queryFlow = MutableStateFlow("")
    private val lastResults = mutableMapOf<String, Place>()

    /** Filas de Photon de la última respuesta: mientras llega la nueva se mantienen debajo de los locales. */
    private var remoteRows: List<SuggestionUi> = emptyList()

    /** null = Photon aún no ha contestado a esta búsqueda (se mantienen las filas remotas anteriores). */
    private data class Outcome(val local: List<LocalHit>, val remote: Result<List<SearchResult>>?, val near: LatLng?)

    /**
     * Lo que se ve al tocar la barra, antes de escribir (petición del cliente, 8-oct): Casa, Trabajo (si están puestos)
     * y como mucho [MAX_SHORTCUT_FAVORITES] favoritos. Solo al buscar un destino (no al elegir Casa/Trabajo).
     */
    private var shortcutRows: List<SuggestionUi> = emptyList()

    init {
        viewModelScope.launch {
            runCatching { preferences.voiceOnline.collect { _state.value = _state.value.copy(voiceOnline = it) } }
        }
        if (dest.purpose == SearchPurpose.DESTINO && savedPlaces.isAvailable) {
            viewModelScope.launch {
                runCatching {
                    combine(savedPlaces.special(), savedPlaces.places(SavedListIds.FAVORITOS)) { special, favorites ->
                        special to favorites
                    }.collect { (special, favorites) ->
                        val near = runCatching { locationProvider.lastKnown()?.position }.getOrNull()
                        val hits = buildList {
                            special[SpecialPlace.CASA]?.let { add(SavedHit(it.place, SpecialPlace.CASA)) }
                            special[SpecialPlace.TRABAJO]?.let { add(SavedHit(it.place, SpecialPlace.TRABAJO)) }
                            favorites.filter { it.special == null }.take(MAX_SHORTCUT_FAVORITES)
                                .forEach { add(SavedHit(it.place, null)) }
                        }
                        hits.forEach { lastResults[it.place.id] = it.place }
                        shortcutRows = hits.map { localRow(it, "", near) }
                        if (_state.value.query.length < 2) _state.value = _state.value.copy(suggestions = shortcutRows)
                    }
                }
            }
        }
        viewModelScope.launch {
            queryFlow
                .debounce(250)
                // distinct ANTES del filtro: borrar hasta 1 carácter y volver a escribir lo mismo debe buscar otra vez.
                .distinctUntilChanged()
                .filter { it.length >= 2 }
                .flatMapLatest { q -> search(q) }
                .collect { (q, outcome) -> apply(q, outcome) }
        }
    }

    private fun search(q: String): Flow<Pair<String, Outcome>> = flow {
        val t0 = android.os.SystemClock.uptimeMillis()
        val near = locationProvider.lastKnown()?.position
        val t1 = android.os.SystemClock.uptimeMillis()
        val local = localHits(q)
        val t2 = android.os.SystemClock.uptimeMillis()
        emit(q to Outcome(local, remote = null, near = near))
        val remote = geocoder.search(q, near)
        val t3 = android.os.SystemClock.uptimeMillis()
        android.util.Log.i("Buscar", "«$q»: ubicación ${t1 - t0} ms, guardados ${t2 - t1} ms, Photon ${t3 - t2} ms (${remote.exceptionOrNull() ?: "${remote.getOrNull()?.size} resultados"})")
        emit(q to Outcome(local, remote = remote, near = near))
    }

    private suspend fun localHits(q: String): List<LocalHit> {
        val saved = safely {
            if (!savedPlaces.isAvailable) return@safely emptyList()
            val results = savedPlaces.searchLocal(q).first()
            val specials = if (results.isEmpty()) emptyMap() else savedPlaces.special().first()
            results.map { r -> SavedHit(r.place, specials.entries.firstOrNull { it.value.place.id == r.place.id }?.key) }
        }
        val markers = safely {
            if (!userMarkers.isAvailable) return@safely emptyList()
            userMarkers.search(q).first().map { m ->
                MarkerHit(m, m.toPlace(fallbackName = m.name ?: m.address ?: markerFallbackName()))
            }
        }
        return LocalFirst.pickLocal(saved, markers, q)
    }

    /** Un fallo de Room no debe dejar Buscar sin Photon. */
    private suspend fun <T> safely(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private fun apply(q: String, outcome: Outcome) {
        // La búsqueda pudo quedarse vieja mientras se esperaba a la red (el usuario borró el texto).
        if (_state.value.query.length < 2) return
        outcome.local.forEach { lastResults[it.place.id] = it.place }
        val localRows = outcome.local.map { localRow(it, q, outcome.near) }
        val remote = outcome.remote
        var error = _state.value.error
        if (remote != null) {
            remote.onSuccess { results ->
                val fresh = LocalFirst.dedupeRemote(results, outcome.local)
                fresh.forEach { lastResults[it.place.id] = it.place }
                remoteRows = fresh.map { remoteRow(it, q) }
                error = null
            }.onFailure {
                remoteRows = emptyList()
                error = context.getString(R.string.search_error_generic)
            }
        } else {
            // Las filas remotas de la búsqueda anterior se quedan hasta que llegue Photon, sin duplicar las locales.
            remoteRows = remoteRows.filter { row -> localRows.none { it.placeId == row.placeId } }
        }
        _state.value = _state.value.copy(suggestions = localRows + remoteRows, error = error)
        // Búsqueda por voz: con la respuesta de Photon ya aquí, se marca la más indicada y empieza la cuenta atrás.
        if (voiceQuery == q && remote != null) {
            voiceQuery = null
            VoicePick.best(q, _state.value.suggestions)?.let { startAutoPick(it.placeId) }
        }
    }

    /**
     * «Gasolinera más cercana», «farmacia», «súper»… por voz: la categoría alrededor de la posición, por cercanía
     * (como el botón de categorías), no por nombre; si no, Photon devolvía sitios que se LLAMAN «Gasolinera» a 140 km.
     * El texto se pone en el campo sin lanzar la búsqueda normal, que pisaría esta lista.
     */
    private fun searchCategoryByVoice(query: String, category: SearchCategory) {
        cancelAutoPick()
        _state.value = _state.value.copy(query = query, suggestions = emptyList(), error = null)
        viewModelScope.launch {
            val near = locationProvider.lastKnown()?.position
            if (near == null) {
                onEvent(SearchEvent.QueryChanged(query))
                return@launch
            }
            geocoder.searchCategory(category, near).onSuccess { results ->
                results.forEach { lastResults[it.place.id] = it.place }
                remoteRows = results.map { remoteRow(it, query) }
                _state.value = _state.value.copy(suggestions = remoteRows)
                val autoGo = runCatching { preferences.voiceAutoGo.first() }.getOrDefault(true)
                remoteRows.firstOrNull()?.takeIf { autoGo }?.let { startAutoPick(it.placeId) }
            }.onFailure {
                _state.value = _state.value.copy(error = context.getString(R.string.search_error_generic))
            }
        }
    }

    /** Texto de la última búsqueda por voz mientras se espera a Photon (null = búsqueda normal o ya resuelta). */
    private var voiceQuery: String? = null
    private var autoPickJob: Job? = null

    /**
     * Cuenta atrás de 10 s sobre la opción más indicada (petición del cliente, 7-oct): si se agota, se navega a ella
     * directamente; tocar cualquier otra fila va a esa sin esperar ([onSuggestionClicked]).
     */
    private fun startAutoPick(placeId: String) {
        autoPickJob?.cancel()
        _state.value = _state.value.copy(autoPick = AutoPickUi(placeId, AUTO_PICK_MS))
        autoPickJob = viewModelScope.launch {
            delay(AUTO_PICK_MS)
            if (_state.value.autoPick?.placeId == placeId) goNow(placeId)
        }
    }

    private fun cancelAutoPick() {
        autoPickJob?.cancel()
        voiceQuery = null
        if (_state.value.autoPick != null) _state.value = _state.value.copy(autoPick = null)
    }

    /** Navegar ya a [placeId]: planificador con `autoStart` (calcula y arranca solo, en coche). */
    private fun goNow(placeId: String) {
        val suggestion = _state.value.suggestions.firstOrNull { it.placeId == placeId } ?: return
        val place = lastResults[placeId]
        place?.let { placeCache.put(it) }
        cancelAutoPick()
        emit(
            SearchEffect.OpenPlanner(
                PlannerDest(
                    destPlaceId = placeId,
                    destName = suggestion.title,
                    destLat = place?.position?.lat,
                    destLon = place?.position?.lon,
                    autoStart = true,
                ),
            ),
        )
    }

    private fun localRow(hit: LocalHit, q: String, near: LatLng?): SuggestionUi {
        val place = hit.place
        val distanceM = near?.let { LocalFirst.haversineM(it, place.position) }
        val distance = distanceM?.let { format.distance(it) }
        return when (hit) {
            is SavedHit -> SuggestionUi(
                placeId = place.id,
                title = place.name,
                match = LocalFirst.matchRanges(place.name, q),
                subtitle = listOfNotNull(place.categoryLabel, place.locality).joinToString(" · ").ifEmpty { place.address },
                distance = distance,
                distanceM = distanceM,
                icon = when (hit.special) {
                    SpecialPlace.CASA -> NIcons.casa
                    SpecialPlace.TRABAJO -> NIcons.marcador
                    null -> NIcons.estrellaLlena
                },
                iconTint = NColors.amarillo,
                kind = SuggestionKind.GUARDADO,
            )
            is MarkerHit -> SuggestionUi(
                placeId = place.id,
                title = place.name,
                match = LocalFirst.matchRanges(place.name, q),
                // Con nombre, la dirección debajo; sin dirección (creado sin red), las coordenadas.
                subtitle = hit.marker.address?.takeIf { it != place.name } ?: CoordsFormat.format(place.position),
                distance = distance,
                distanceM = distanceM,
                icon = MarkerIcons.drawable(hit.marker.icon),
                iconTint = NColors.g95,
                kind = SuggestionKind.MARCADOR,
            )
        }
    }

    private fun remoteRow(r: SearchResult, q: String) = SuggestionUi(
        placeId = r.place.id,
        title = r.place.name,
        match = LocalFirst.matchRanges(r.place.name, q),
        subtitle = listOfNotNull(r.place.categoryLabel, r.place.locality).joinToString(" · ").ifEmpty { null },
        distance = r.distanceM?.let { format.distance(it) },
        distanceM = r.distanceM,
        icon = r.place.category?.let { NIcons.poi(it) } ?: NIcons.marcador,
        iconTint = NColors.g95,
        kind = SuggestionKind.REMOTO,
    )

    private fun markerFallbackName(): String = context.getString(com.nothingmaps.core.ui.R.string.saved_marker_default_name)

    fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.QueryChanged -> {
                // Con menos de 2 caracteres no hay búsqueda (el flow las filtra): sin esto, las
                // sugerencias de la búsqueda anterior se quedaban en pantalla al borrar el texto.
                val short = event.q.length < 2
                if (short) remoteRows = emptyList()
                cancelAutoPick() // escribir a mano para la cuenta atrás de la voz
                _state.value = _state.value.copy(
                    query = event.q,
                    suggestions = if (short) shortcutRows else _state.value.suggestions,
                    error = if (short) null else _state.value.error,
                )
                queryFlow.value = event.q
            }
            SearchEvent.Back -> {
                cancelAutoPick()
                emit(SearchEffect.Close)
            }
            // Con la cuenta atrás de la voz en marcha, tocar una fila (la marcada u otra) navega a ella ya.
            is SearchEvent.SuggestionClicked ->
                if (_state.value.autoPick != null) goNow(event.placeId) else onSuggestionClicked(event.placeId)
            is SearchEvent.VoiceResult -> onVoice(event.text)
            SearchEvent.VoiceNotHeard -> viewModelScope.launch { if (heraEnabled()) voiceReply.notHeard() }
        }
    }

    private fun onSuggestionClicked(placeId: String) {
        val suggestion = _state.value.suggestions.firstOrNull { it.placeId == placeId } ?: return
        val place = lastResults[placeId]
        place?.let { placeCache.put(it) }
        viewModelScope.launch {
            when (_state.value.purpose) {
                SearchPurpose.DESTINO -> {
                    // Ajuste D-46 (respuesta del cliente): con la ficha activada, Explorar abre la hoja del lugar
                    // (estrella + «Cómo llegar»); desactivada, directo al planificador como antes.
                    val openSheet = runCatching { preferences.openPlaceSheet.first() }.getOrDefault(true)
                    if (openSheet) {
                        effectChannel.send(SearchEffect.ReturnPicked(placeId))
                    } else {
                        effectChannel.send(
                            SearchEffect.OpenPlanner(
                                // Con coordenadas: sin ellas el planificador se quedaba en «Elige destino».
                                PlannerDest(
                                    destPlaceId = placeId,
                                    destName = suggestion.title,
                                    destLat = place?.position?.lat,
                                    destLon = place?.position?.lon,
                                ),
                            ),
                        )
                    }
                }
                // ELEGIR_CASA/ELEGIR_TRABAJO (§2.5): mismo mecanismo de retorno; Guardados llama a setSpecial()
                // con el Place de la caché según el propósito.
                SearchPurpose.ORIGEN_PLANIFICADOR, SearchPurpose.DESTINO_PLANIFICADOR,
                SearchPurpose.ELEGIR_CASA, SearchPurpose.ELEGIR_TRABAJO -> {
                    effectChannel.send(SearchEffect.ReturnPicked(placeId))
                }
            }
        }
    }

    /**
     * Voz (plan-radares-voz.md §5): «llévame a casa / al trabajo» abre el planificador con ese destino si está
     * guardado (solo al buscar destino); cualquier otra cosa se busca con el texto limpio.
     */
    private fun onVoice(text: String) {
        val command = VoiceCommand.parse(text)
        val special = when (command) {
            VoiceCommand.Home -> SpecialPlace.CASA
            VoiceCommand.Work -> SpecialPlace.TRABAJO
            is VoiceCommand.Search -> null
        }
        if (special == null || _state.value.purpose != SearchPurpose.DESTINO) {
            val query = (command as? VoiceCommand.Search)?.query ?: text.trim()
            viewModelScope.launch { if (heraEnabled()) voiceReply.reply(VoiceCommand.Search(query)) }
            val category = VoiceCommand.categoryOf(query)
            if (category != null && _state.value.purpose == SearchPurpose.DESTINO) {
                searchCategoryByVoice(query, category)
                return
            }
            onEvent(SearchEvent.QueryChanged(query))
            // Solo al buscar destino (elegir origen, Casa o Trabajo no arranca ningún viaje) y con el ajuste
            // «Ir directo al buscar por voz»; Photon tarda más que esto en contestar, así que no se pierde la respuesta.
            if (_state.value.purpose == SearchPurpose.DESTINO) {
                viewModelScope.launch {
                    if (runCatching { preferences.voiceAutoGo.first() }.getOrDefault(true)) voiceQuery = query
                }
            }
            return
        }
        viewModelScope.launch {
            val saved = safely { listOfNotNull(savedPlaces.special().first()[special]) }.firstOrNull()
            if (heraEnabled()) voiceReply.reply(command, saved = saved != null)
            if (saved == null) {
                val msg = if (special == SpecialPlace.CASA) R.string.voice_no_home else R.string.voice_no_work
                _state.value = _state.value.copy(error = context.getString(msg))
                return@launch
            }
            val place = saved.place
            placeCache.put(place)
            effectChannel.send(
                SearchEffect.OpenPlanner(
                    PlannerDest(destPlaceId = place.id, destName = place.name, destLat = place.position.lat, destLon = place.position.lon),
                ),
            )
        }
    }

    /** «Frases y avisos de Hera» (Ajustes): también gobierna las respuestas habladas de la búsqueda por voz. */
    private suspend fun heraEnabled(): Boolean = runCatching { preferences.heraPhrases.first() }.getOrDefault(true)

    private fun emit(effect: SearchEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }
}

/** Cuenta atrás antes de ir solo a la opción más indicada tras una búsqueda por voz. */
private const val AUTO_PICK_MS = 10_000L
private const val MAX_SHORTCUT_FAVORITES = 3
