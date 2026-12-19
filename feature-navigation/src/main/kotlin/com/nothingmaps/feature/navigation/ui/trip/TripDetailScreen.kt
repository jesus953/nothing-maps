package com.nothingmaps.feature.navigation.ui.trip

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.NothingMap
import com.nothingmaps.core.map.rememberNothingMapState
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.core.nav.TripDest
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.navigation.trip.TripEndUi
import com.nothingmaps.feature.navigation.trip.TripSummaryOverlay
import com.nothingmaps.feature.navigation.trip.contentPadding
import com.nothingmaps.feature.navigation.trip.rememberTripSummaryMapHolder
import com.nothingmaps.feature.navigation.trip.summaryMarkers
import com.nothingmaps.feature.navigation.trip.toTripEndUi
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Estado del resumen de un viaje guardado: cargando, encontrado o ya no existe. */
sealed interface TripDetailUiState {
    data object Loading : TripDetailUiState
    data object Missing : TripDetailUiState
    data class Loaded(val summary: TripEndUi) : TripDetailUiState
}

/**
 * Resumen de un viaje del historial ([TripDest]). Sigue al repositorio: si la altimetría llega después de abrirlo
 * (viaje recién terminado), aparece sola.
 */
@HiltViewModel
class TripDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    history: TripHistoryRepository,
) : ViewModel() {
    private val tripId = savedStateHandle.toRoute<TripDest>().tripId
    private val format = FormatUseCase()

    val state: StateFlow<TripDetailUiState> = history.trips()
        .map { trips ->
            trips.firstOrNull { it.id == tripId }?.let { TripDetailUiState.Loaded(it.toTripEndUi(format)) }
                ?: TripDetailUiState.Missing
        }
        .catch { emit(TripDetailUiState.Missing) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripDetailUiState.Loading)
}

/** Registra [TripDest] en el `NavHost` de `:app`. */
fun NavGraphBuilder.tripDetailScreen(onBack: () -> Unit) {
    composable<TripDest> {
        val viewModel: TripDetailViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(state) { if (state is TripDetailUiState.Missing) onBack() }
        BackHandler { onBack() }
        TripDetailScreen(state = state, onClose = onBack)
    }
}

/** El mismo resumen de fin de ruta, sobre su propio mapa, con el recorrido completo encuadrado. */
@Composable
fun TripDetailScreen(state: TripDetailUiState, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val mapState = rememberNothingMapState()
    val holder = rememberTripSummaryMapHolder()
    val summary = (state as? TripDetailUiState.Loaded)?.summary
    val trace = summary?.trace
    val padding = holder.contentPadding(trace)

    Box(modifier = modifier.fillMaxSize().background(NColors.negro)) {
        NothingMap(
            state = mapState,
            modifier = Modifier.fillMaxSize(),
            routes = listOfNotNull(trace?.route),
            markers = trace.summaryMarkers(),
            interactive = true,
            contentPadding = padding ?: PaddingValues(),
            onUserGesture = holder::onUserGesture,
        )
        if (summary != null) {
            TripSummaryOverlay(summary = summary, mapState = mapState, holder = holder, padding = padding, onClose = onClose)
        }
    }
}
