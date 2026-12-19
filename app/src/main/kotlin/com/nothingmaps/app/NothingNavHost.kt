package com.nothingmaps.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.nothingmaps.core.nav.ExploreDest
import com.nothingmaps.core.nav.NavigationDest
import com.nothingmaps.core.nav.StepsDest
import com.nothingmaps.core.nav.RecordDest
import com.nothingmaps.core.nav.RecordingDest
import com.nothingmaps.core.nav.TripDest
import com.nothingmaps.feature.navigation.ui.record.recordScreen
import com.nothingmaps.feature.navigation.ui.record.recordingScreen
import com.nothingmaps.feature.navigation.ui.session.ActiveSessionViewModel
import com.nothingmaps.feature.navigation.ui.session.LiveSession
import com.nothingmaps.feature.navigation.ui.trip.tripDetailScreen
import com.nothingmaps.feature.navigation.ui.navigation.navigationScreen
import com.nothingmaps.feature.navigation.ui.steps.stepsScreen
import com.nothingmaps.feature.routes.planner.plannerScreen
import com.nothingmaps.feature.saved.ui.savedScreen
import com.nothingmaps.feature.search.explore.exploreScreen
import com.nothingmaps.feature.search.search.searchScreen
import com.nothingmaps.feature.settings.settings.settingsScreen

/**
 * T4.0: las 5 rutas tipadas de §2.6 (Explorar, Buscar, Planificador, Navegación, Pasos), más la pestaña «Rutas»
 * (grabar recorrido libre: `RecordDest` → `RecordingDest`) y el resumen de un viaje del historial (`TripDest`).
 */
@Composable
fun NothingNavHost() {
    val navController = rememberNavController()
    // Con una sesión viva (navegación o grabación) la app vuelve siempre a su pantalla: al arrancar, al tocar la
    // notificación y al volver desde recientes (cada vez que la actividad pasa a STARTED).
    val sessions: ActiveSessionViewModel = hiltViewModel()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(navController, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            sessions.consume()?.let { navController.goToLiveSession(it) }
        }
    }
    NavHost(
        navController = navController,
        startDestination = ExploreDest,
        // Fundido corto (brief §13.9: 200 ms); los deslizamientos por defecto son lentos y tironean con el mapa.
        enterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) },
        exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) },
        popEnterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) },
        popExitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) },
    ) {
        exploreScreen(
            navController,
            onOpenSettings = { navController.navigate(com.nothingmaps.core.nav.SettingsDest) },
            // Ficha de lugar colapsada (D-46, G.7): `PlaceSheetRoute` monta su propio `PlaceSheetViewModel`
            // (`hiltViewModel(key = placeId)`), :app solo la engancha en el slot de Explorar.
            placeSheet = { placeId, onDirections, onDismiss ->
                com.nothingmaps.feature.place.PlaceSheetRoute(placeId = placeId, onDirections = onDirections, onDismiss = onDismiss)
            },
        )
        searchScreen(navController)
        plannerScreen(navController)
        navigationScreen(
            onOpenSteps = { navController.navigate(com.nothingmaps.core.nav.StepsDest(com.nothingmaps.core.nav.StepsSource.NAVEGACION)) },
            onExit = { navController.popBackStack(ExploreDest, inclusive = false) },
        )
        stepsScreen(
            onBack = { navController.popBackStack() },
            onOpenNavigation = { navController.navigate(com.nothingmaps.core.nav.NavigationDest) },
        )
        recordScreen(
            onOpenRecording = { navController.navigate(RecordingDest) { launchSingleTop = true } },
            onOpenTrip = { id -> navController.navigate(TripDest(id)) },
            onExplore = { navController.popBackStack(ExploreDest, inclusive = false) },
            onSaved = { navController.navigate(com.nothingmaps.core.nav.SavedDest) { popUpTo(ExploreDest); launchSingleTop = true } },
            onSettings = { navController.navigate(com.nothingmaps.core.nav.SettingsDest) { launchSingleTop = true } },
        )
        recordingScreen(
            onExit = {
                // Vuelve a la pestaña «Rutas» (si se llegó de otro sitio, la pone encima de Explorar).
                if (!navController.popBackStack(RecordDest, inclusive = false)) {
                    navController.navigate(RecordDest) { popUpTo(ExploreDest) }
                }
            },
        )
        tripDetailScreen(onBack = { navController.popBackStack() })
        // Pestaña ☆ «Guardados» (índice 2 de NBottomBar, G.10): autocontenida, navega ella misma.
        savedScreen(navController)
        // Ajustes (§9.9, D-46 + G.17): se abre desde el avatar de Explorar y desde la pestaña «Tú».
        settingsScreen(onClose = { navController.popBackStack() })
    }
}

/** Lleva a la pantalla de [live] salvo que ya se esté en ella (o, en navegación, en sus Pasos). */
private fun NavController.goToLiveSession(live: LiveSession) {
    val current = currentDestination
    when (live) {
        LiveSession.NAVEGACION ->
            if (current?.hasRoute<NavigationDest>() != true && current?.hasRoute<StepsDest>() != true) {
                navigate(NavigationDest) { launchSingleTop = true }
            }
        LiveSession.GRABACION ->
            if (current?.hasRoute<RecordingDest>() != true) navigate(RecordingDest) { launchSingleTop = true }
        LiveSession.RECUPERAR ->
            if (current?.hasRoute<RecordDest>() != true && current?.hasRoute<RecordingDest>() != true) {
                navigate(RecordDest) { launchSingleTop = true }
            }
    }
}
