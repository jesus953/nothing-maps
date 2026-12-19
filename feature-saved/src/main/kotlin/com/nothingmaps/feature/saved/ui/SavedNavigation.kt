package com.nothingmaps.feature.saved.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.map.thumbnail.MapThumbnailProvider
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.nav.ExploreDest
import com.nothingmaps.core.nav.RESULT_FOCUS_MARKER_ID
import com.nothingmaps.core.nav.RESULT_FOCUS_PLACE_ID
import com.nothingmaps.core.nav.RESULT_PICKED_PLACE_ID
import com.nothingmaps.core.nav.RecordDest
import com.nothingmaps.core.nav.SavedDest
import com.nothingmaps.core.nav.SearchDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.nav.TripDest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Registra [SavedDest] (pestaña ☆ «Guardados», índice 2 de `NBottomBar`, G.10) en el `NavHost` de `:app`.
 * Autocontenido (no pide parámetros externos, a diferencia de `exploreScreen`/`settingsScreen`): navega él
 * mismo con [navController], igual que `onOpenRecord` dentro de `exploreScreen`.
 */
fun NavGraphBuilder.savedScreen(navController: NavController) {
    composable<SavedDest> { backStackEntry ->
        val viewModel: SavedViewModel = hiltViewModel()
        val thumbnails: SavedThumbnailsViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()

        // «Añadir casa/trabajo» (Buscar ELEGIR_CASA/ELEGIR_TRABAJO): se acuerda de cuál pidió mientras Buscar
        // devuelve el resultado por el mismo RESULT_PICKED_PLACE_ID que usa Explorar (D-46).
        var pendingSpecial by remember { mutableStateOf<SpecialPlace?>(null) }

        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is SavedEffect.FocusPlace -> {
                        navController.previousBackStackEntry?.savedStateHandle?.set(RESULT_FOCUS_PLACE_ID, effect.placeId)
                        navController.popBackStack(ExploreDest, inclusive = false)
                    }
                    is SavedEffect.FocusMarker -> {
                        navController.previousBackStackEntry?.savedStateHandle?.set(RESULT_FOCUS_MARKER_ID, effect.id)
                        navController.popBackStack(ExploreDest, inclusive = false)
                    }
                    is SavedEffect.OpenPlanner -> navController.navigate(effect.dest)
                    is SavedEffect.PickSpecial -> {
                        pendingSpecial = if (effect.purpose == SearchPurpose.ELEGIR_CASA) SpecialPlace.CASA else SpecialPlace.TRABAJO
                        navController.navigate(SearchDest(effect.purpose))
                    }
                    is SavedEffect.OpenTrip -> navController.navigate(TripDest(effect.tripId))
                    SavedEffect.OpenExplore -> navController.popBackStack(ExploreDest, inclusive = false)
                    SavedEffect.OpenRoutes -> navController.navigate(RecordDest) { launchSingleTop = true }
                    SavedEffect.OpenSettings -> navController.navigate(com.nothingmaps.core.nav.SettingsDest) { launchSingleTop = true }
                }
            }
        }

        val pickedPlaceId by backStackEntry.savedStateHandle
            .getStateFlow<String?>(RESULT_PICKED_PLACE_ID, null)
            .collectAsStateWithLifecycle()
        LaunchedEffect(pickedPlaceId) {
            val kind = pendingSpecial
            val placeId = pickedPlaceId
            if (kind != null && placeId != null) {
                viewModel.onEvent(SavedEvent.SpecialPicked(kind, placeId))
                pendingSpecial = null
                backStackEntry.savedStateHandle[RESULT_PICKED_PLACE_ID] = null
            }
        }

        SavedScreen(
            state = state,
            onEvent = viewModel::onEvent,
            thumbnailProvider = thumbnails.provider,
        )
    }
}

/**
 * [MapThumbnailProvider] no es un `@HiltViewModel` (es un singleton de `:core-map`, D-48, también usado por el
 * coche): este envoltorio mínimo es solo para obtenerlo con `hiltViewModel()` dentro de un `composable` sin
 * añadirlo al constructor de [SavedViewModel] (G.8, congelado) ni tocar `SceneChanges`/Android Auto. Sin lógica
 * propia: puro cableado de Hilt, permitido por el brief («nada de lógica de negocio... en la UI»).
 */
@HiltViewModel
internal class SavedThumbnailsViewModel @Inject constructor(val provider: MapThumbnailProvider) : ViewModel()
