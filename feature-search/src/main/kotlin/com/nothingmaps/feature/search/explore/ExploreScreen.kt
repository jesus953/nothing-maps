package com.nothingmaps.feature.search.explore

import kotlinx.coroutines.flow.debounce
import androidx.compose.foundation.layout.statusBarsPadding
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.nothingmaps.core.ui.components.composite.nav.WarningPill
import kotlin.math.abs
import kotlinx.coroutines.delay
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NothingMap
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.rememberNothingMapState
import com.nothingmaps.core.nav.ExploreDest
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.RESULT_PICKED_PLACE_ID
import com.nothingmaps.core.nav.RecordDest
import com.nothingmaps.core.nav.SavedDest
import com.nothingmaps.core.nav.SearchDest
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.components.basic.NFabVariant
import com.nothingmaps.core.ui.components.basic.NSheet
import com.nothingmaps.core.ui.components.basic.NSheetState
import com.nothingmaps.core.ui.components.composite.NBottomBar
import com.nothingmaps.core.ui.components.composite.NBottomBarItem
import com.nothingmaps.core.ui.components.composite.NSearchBar
import com.nothingmaps.core.ui.components.composite.NSearchBarMode
import com.nothingmaps.core.ui.components.saved.LongPressSheetContent
import com.nothingmaps.core.ui.components.saved.MarkerEditor
import com.nothingmaps.core.ui.components.saved.MarkerSheetContent
import com.nothingmaps.core.ui.components.saved.UndoPill
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.search.R

private const val LOCATE_ZOOM = 16.5
private const val INITIAL_CAMERA_TRIES = 30
/** Zoom mínimo al abrir la ficha de un lugar: calles y negocios de alrededor a la vista. */
private const val PLACE_ZOOM = 16.0

/**
 * [placeSheet]: hueco de la ficha de lugar colapsada (D-46, plan §2.7) — `@Composable (placeId, onDirections,
 * onDismiss) -> Unit`, montado por `:feature-place` (`PlaceSheetRoute`) y enchufado por `NothingNavHost`. Se abre
 * cuando `state.selection` es `ExploreSelection.Lugar` (POI, resultado de Buscar o guardado tocado con
 * `openPlaceSheet` activado); con el ajuste desactivado, `ExploreViewModel` va directo al planificador y este
 * slot no llega a invocarse.
 */
fun NavGraphBuilder.exploreScreen(
    navController: NavController,
    onOpenSettings: () -> Unit,
    placeSheet: @Composable (placeId: String, onDirections: (PlannerDest) -> Unit, onDismiss: () -> Unit) -> Unit = { _, _, _ -> },
) {
    composable<ExploreDest> { backStackEntry ->
        // Buscar (DESTINO) vuelve con el id elegido en el savedStateHandle de esta propia entrada (mismo patrón
        // que el planificador, D-46): se consume una vez para no reabrir el planificador al recomponer.
        val pickedPlaceId by backStackEntry.savedStateHandle
            .getStateFlow<String?>(RESULT_PICKED_PLACE_ID, null)
            .collectAsStateWithLifecycle()

        ExploreRoute(
            pickedPlaceId = pickedPlaceId,
            onPickedConsumed = { backStackEntry.savedStateHandle[RESULT_PICKED_PLACE_ID] = null },
            onOpenSearch = { navController.navigate(SearchDest()) },
            onOpenVoiceSearch = { navController.navigate(SearchDest(voice = true)) },
            onOpenPlanner = { dest -> navController.navigate(dest) },
            onOpenRecord = { navController.navigate(RecordDest) { launchSingleTop = true } },
            onOpenSaved = { navController.navigate(SavedDest) { launchSingleTop = true } },
            onOpenSettings = onOpenSettings,
            placeSheet = placeSheet,
        )
    }
}

@Composable
private fun ExploreRoute(
    pickedPlaceId: String?,
    onPickedConsumed: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenVoiceSearch: () -> Unit,
    onOpenPlanner: (PlannerDest) -> Unit,
    onOpenRecord: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenSettings: () -> Unit,
    placeSheet: @Composable (placeId: String, onDirections: (PlannerDest) -> Unit, onDismiss: () -> Unit) -> Unit,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()

    LaunchedEffect(pickedPlaceId) {
        pickedPlaceId?.let {
            viewModel.onEvent(ExploreEvent.PlacePicked(it))
            onPickedConsumed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ExploreEffect.OpenSearch -> onOpenSearch()
                ExploreEffect.OpenVoiceSearch -> onOpenVoiceSearch()
                is ExploreEffect.OpenPlanner -> onOpenPlanner(effect.dest)
                ExploreEffect.OpenRecord -> onOpenRecord()
                ExploreEffect.OpenSaved -> onOpenSaved()
                ExploreEffect.OpenSettings -> onOpenSettings()
            }
        }
    }

    ExploreScreen(
        state = state,
        puckPosition = location?.first?.position,
        puckAccuracyM = location?.first?.accuracyM ?: 0f,
        puckHeading = location?.second,
        onEvent = viewModel::onEvent,
        placeSheet = placeSheet,
    )
}

@Composable
private fun ExploreScreen(
    state: ExploreUiState,
    puckPosition: com.nothingmaps.core.model.LatLng?,
    puckAccuracyM: Float,
    puckHeading: Float?,
    onEvent: (ExploreEvent) -> Unit,
    placeSheet: @Composable (placeId: String, onDirections: (PlannerDest) -> Unit, onDismiss: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val mapState = rememberNothingMapState()
    // Guardados con la pantalla (repaso 8-oct): al volver de Ajustes o de otra pestaña con el mapa movido, el mapa vuelve
    // a estar donde lo dejaste en vez de saltar a tu posición.
    var following by rememberSaveable { mutableStateOf(true) }
    var lastCamera by rememberSaveable { mutableStateOf<DoubleArray?>(null) }
    LaunchedEffect(Unit) {
        lastCamera?.takeIf { !following }?.let { (lat, lon, zoom) -> mapState.moveTo(com.nothingmaps.core.model.LatLng(lat, lon), zoom, animate = false) }
        mapState.camera.collect { c -> lastCamera = doubleArrayOf(c.target.lat, c.target.lon, c.zoom) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onEvent(ExploreEvent.PermissionResult(granted))
    }
    LaunchedEffect(Unit) {
        val granted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            onEvent(ExploreEvent.PermissionResult(true))
        } else {
            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    // El modo de seguimiento va puesto desde el principio: así el primer puck (la última posición conocida, sin
    // esperar al primer fix) dispara la entrada animada de NothingMapState.
    LaunchedEffect(Unit) { if (following) mapState.follow(FollowMode.NorteArriba(EXPLORE_ZOOM)) }
    LaunchedEffect(state.hasPermission) {
        if (state.hasPermission && following) mapState.follow(FollowMode.NorteArriba(EXPLORE_ZOOM))
    }
    // Sin puck, el mapa arranca en la última posición conocida o, sin ella, en España a zoom 5 (nunca en el mundo).
    // El mapa se engancha de forma asíncrona, así que se insiste hasta que la cámara llega. Solo UNA vez y nunca tras
    // un gesto: la ubicación vuelve a empezar vacía al reengancharse (`onStart { emit(null) }`) y este efecto, que
    // depende de «sin puck», devolvía el mapa a la posición de arranque mientras lo movías (vídeo del 7-oct).
    var initialPlaced by remember { mutableStateOf(false) }
    if (puckPosition != null) initialPlaced = true
    LaunchedEffect(state.initialCamera, state.initialZoom, puckPosition == null) {
        val target = state.initialCamera ?: return@LaunchedEffect
        if (puckPosition != null || initialPlaced || !following) return@LaunchedEffect
        repeat(INITIAL_CAMERA_TRIES) {
            if (!following) return@LaunchedEffect
            val current = mapState.camera.value
            if (abs(current.target.lat - target.lat) < 1e-4 && abs(current.target.lon - target.lon) < 1e-4 &&
                abs(current.zoom - state.initialZoom) < 0.01
            ) {
                initialPlaced = true
                return@LaunchedEffect
            }
            mapState.moveTo(target, state.initialZoom, animate = false)
            delay(200)
        }
        initialPlaced = true
    }
    LaunchedEffect(puckPosition, following) {
        if (following && puckPosition != null) mapState.follow(FollowMode.NorteArriba(EXPLORE_ZOOM))
    }
    // Ficha de un lugar (resultado de Buscar, guardado o POI): la cámara deja de seguir al puck y va al lugar; antes
    // se quedaba en la posición del usuario y el lugar buscado (p. ej. a 15 km) no se veía.
    val placeSelection = state.selection as? ExploreSelection.Lugar
    LaunchedEffect(placeSelection?.placeId) {
        val place = placeSelection ?: return@LaunchedEffect
        following = false
        mapState.follow(FollowMode.Ninguno)
        mapState.moveTo(place.position, maxOf(mapState.camera.value.zoom, PLACE_ZOOM))
    }

    // Radares de la zona (F10, con el ajuste activado): se piden cuando la cámara se para.
    LaunchedEffect(mapState) {
        mapState.camera
            .debounce(400)
            .collect { cam -> onEvent(ExploreEvent.ViewportChanged(cam.target, cam.zoom)) }
    }

    // Atrás con una hoja abierta la cierra en vez de salir de Explorar (plan §2.7).
    BackHandler(enabled = state.selection != null) { onEvent(ExploreEvent.SelectionDismissed) }

    Box(modifier = Modifier.fillMaxSize().background(NColors.negro)) {
        NothingMap(
            state = mapState,
            modifier = Modifier.fillMaxSize(),
            markers = MapMarkers(
                puck = puckPosition?.let { PuckMarker(it, puckAccuracyM, puckHeading) },
                marked = (state.selection as? ExploreSelection.PuntoMarcado)?.point
                    ?: (state.selection as? ExploreSelection.EditorMarcador)?.takeIf { it.markerId == null }?.point
                    ?: placeSelection?.position,
                userMarkers = state.userMarkers,
                savedPins = state.savedPins,
                radars = state.radars,
            ),
            onPoiClick = { poi -> onEvent(ExploreEvent.PoiClicked(poi)) },
            onLongPress = { point -> onEvent(ExploreEvent.LongPressed(point)) },
            onUserMarkerClick = { id -> onEvent(ExploreEvent.UserMarkerClicked(id)) },
            onSavedPlaceClick = { placeId -> onEvent(ExploreEvent.SavedPinClicked(placeId)) },
            onUserGesture = { following = false },
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                .clickable { onEvent(ExploreEvent.SearchClicked) },
        ) {
            // El avatar tiene su propio `clickable` (abre Ajustes, D-46/G.17); consume el toque antes de que
            // llegue al del Box exterior, así que no dispara también `SearchClicked`.
            NSearchBar(
                mode = NSearchBarMode.FLOATING,
                onAvatarClick = { onEvent(ExploreEvent.SettingsClicked) },
                onMicClick = { onEvent(ExploreEvent.VoiceClicked) },
            )
        }

        if (state.locationOff) {
            // Aviso (§3.3: icono `aviso` amarillo, texto g95): abre los ajustes de ubicación del sistema o, si lo que
            // falta es el permiso, los de la app. Al volver, MainActivity.onResume relee el estado y el puck aparece.
            WarningPill(
                text = stringResource(R.string.explore_location_off),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 84.dp)
                    .clickable {
                        val intent = if (state.systemLocationOff) {
                            Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                        } else {
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        }
                        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
            )
        }

        NFab(
            icon = NIcons.ubicar,
            contentDescription = stringResource(R.string.explore_cd_my_location),
            onClick = {
                following = true
                puckPosition?.let { mapState.follow(FollowMode.NorteArriba(LOCATE_ZOOM)) }
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 168.dp),
        )
        NFab(
            icon = NIcons.ruta,
            contentDescription = stringResource(R.string.explore_cd_plan_route),
            onClick = { onEvent(ExploreEvent.RoutesFabClicked) },
            variant = NFabVariant.ROUTES,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 100.dp),
        )

        NBottomBar(
            items = listOf(
                NBottomBarItem(NIcons.mapa, stringResource(com.nothingmaps.core.ui.R.string.tab_explorar)),
                NBottomBarItem(NIcons.ruta, stringResource(com.nothingmaps.core.ui.R.string.tab_rutas)),
                NBottomBarItem(NIcons.estrella, stringResource(com.nothingmaps.core.ui.R.string.tab_guardados)),
                NBottomBarItem(NIcons.usuario, stringResource(com.nothingmaps.core.ui.R.string.tab_tu)),
            ),
            selectedIndex = 0,
            // «Rutas» = grabar recorrido libre; el planificador sigue en el FAB rojo y en Buscar.
            onSelected = { index ->
                when (index) {
                    1 -> onEvent(ExploreEvent.RecordTabClicked)
                    2 -> onEvent(ExploreEvent.SavedTabClicked)
                    3 -> onEvent(ExploreEvent.SettingsClicked)
                }
            },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
        )

        // Hoja de pulsación larga / marcador / editor / ficha de lugar (plan §4, D-46): comparten sitio, solo una
        // a la vez. `Lugar` la monta el slot `placeSheet` (otra instancia, `PlaceSheetRoute` de `:feature-place`).
        when (val selection = state.selection) {
            is ExploreSelection.Lugar -> placeSheet(
                selection.placeId,
                { dest -> onEvent(ExploreEvent.PlaceSheetDirections(dest)) },
                { onEvent(ExploreEvent.SelectionDismissed) },
            )
            is ExploreSelection.PuntoMarcado -> NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = LONG_PRESS_SHEET_HEIGHT,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                LongPressSheetContent(
                    address = selection.address,
                    loadingAddress = selection.loadingAddress,
                    distanceLabel = selection.distanceLabel,
                    onDirections = { onEvent(ExploreEvent.DirectionsClicked) },
                    onPutMarker = { onEvent(ExploreEvent.PutMarkerClicked) },
                )
            }
            is ExploreSelection.EditorMarcador -> NSheet(
                state = NSheetState.EXPANDED,
                expandedHeight = MARKER_EDITOR_SHEET_HEIGHT,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                MarkerEditor(
                    selectedIcon = selection.icon,
                    onIconSelected = { onEvent(ExploreEvent.MarkerIconPicked(it)) },
                    name = selection.name,
                    onNameChange = { onEvent(ExploreEvent.MarkerNameChanged(it)) },
                    onSave = { onEvent(ExploreEvent.MarkerSaveClicked) },
                    onCancel = { onEvent(ExploreEvent.SelectionDismissed) },
                    saving = selection.saving,
                )
            }
            is ExploreSelection.Marcador -> NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = MARKER_SHEET_HEIGHT,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                MarkerSheetContent(
                    icon = selection.icon,
                    name = selection.name,
                    address = selection.address,
                    onDirections = { onEvent(ExploreEvent.DirectionsClicked) },
                    onEdit = { onEvent(ExploreEvent.MarkerEditClicked) },
                    onDelete = { onEvent(ExploreEvent.MarkerDeleteClicked) },
                )
            }
            null -> Unit
        }

        state.undo?.let { undo ->
            UndoPill(
                undo = undo,
                onActionClick = { onEvent(ExploreEvent.UndoClicked) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp),
            )
        }
    }
}

private val LONG_PRESS_SHEET_HEIGHT = 200.dp
private val MARKER_SHEET_HEIGHT = 200.dp
private val MARKER_EDITOR_SHEET_HEIGHT = 460.dp
