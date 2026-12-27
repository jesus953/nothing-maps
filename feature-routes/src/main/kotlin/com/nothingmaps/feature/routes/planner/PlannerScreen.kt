package com.nothingmaps.feature.routes.planner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.saved.SaveToListSheet
import com.nothingmaps.core.ui.components.saved.UndoPill
import com.nothingmaps.core.ui.model.SaveListRowUi
import com.nothingmaps.core.ui.model.SaveTargetsUi
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NothingMap
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.rememberNothingMapState
import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.nav.NavigationDest
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.RESULT_PICKED_PLACE_ID
import com.nothingmaps.core.nav.SearchDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.nav.StepsDest
import com.nothingmaps.core.nav.StepsSource
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.components.composite.routes.AlternativeRow
import com.nothingmaps.core.ui.components.composite.routes.ElevationBlock
import com.nothingmaps.core.ui.components.composite.routes.FirstSteps
import com.nothingmaps.core.ui.components.composite.routes.ModeTabs
import com.nothingmaps.core.ui.components.composite.routes.OriginDestinationCard
import com.nothingmaps.core.ui.components.composite.routes.RouteSheetHeader
import com.nothingmaps.core.ui.components.composite.routes.RouteTagsRow
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.routes.R

fun NavGraphBuilder.plannerScreen(navController: NavController) {
    composable<PlannerDest> { backStackEntry ->
        val picked by backStackEntry.savedStateHandle
            .getStateFlow<String?>(RESULT_PICKED_PLACE_ID, null)
            .collectAsStateWithLifecycle()

        PlannerRoute(
            pickedPlaceId = picked,
            onPickedConsumed = { backStackEntry.savedStateHandle[RESULT_PICKED_PLACE_ID] = null },
            onOpenSearch = { purpose -> navController.navigate(SearchDest(purpose)) },
            onOpenSteps = { navController.navigate(StepsDest(StepsSource.PLANIFICADOR)) },
            onOpenNavigation = {
                // Con autoStart (búsqueda por voz) el planificador sale de la pila: al cerrar la navegación no se
                // vuelve a él, que se relanzaría solo (visto el 7-oct: el viaje de prueba volvió a arrancar).
                val autoStart = backStackEntry.toRoute<PlannerDest>().autoStart
                navController.navigate(NavigationDest) {
                    if (autoStart) popUpTo(backStackEntry.destination.id) { inclusive = true }
                }
            },
            onClose = { navController.popBackStack() },
        )
    }
}

@Composable
private fun PlannerRoute(
    pickedPlaceId: String?,
    onPickedConsumed: () -> Unit,
    onOpenSearch: (SearchPurpose) -> Unit,
    onOpenSteps: () -> Unit,
    onOpenNavigation: () -> Unit,
    onClose: () -> Unit,
    viewModel: PlannerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlannerEffect.OpenSearch -> onOpenSearch(effect.purpose)
                PlannerEffect.OpenSteps -> onOpenSteps()
                PlannerEffect.OpenNavigation -> onOpenNavigation()
                PlannerEffect.Close -> onClose()
            }
        }
    }
    LaunchedEffect(pickedPlaceId) {
        if (pickedPlaceId != null) {
            // El VM recuerda a qué campo pertenece (guardado al emitir OriginClicked/DestinationClicked).
            viewModel.onEvent(PlannerEvent.PlacePicked(pickedPlaceId))
            onPickedConsumed()
        }
    }

    PlannerScreen(state = state, onEvent = viewModel::onEvent, locationProvider = viewModel.locationProvider)
}

@Composable
private fun PlannerScreen(
    state: PlannerUiState,
    onEvent: (PlannerEvent) -> Unit,
    locationProvider: com.nothingmaps.core.model.LocationProvider,
) {
    val mapState = rememberNothingMapState()
    var userMoved by remember { mutableStateOf(false) }
    var fitted by remember { mutableStateOf(false) }
    var centeredOnUser by remember { mutableStateOf(false) }
    var puck by remember { mutableStateOf<PuckMarker?>(null) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.flow.combine(
            locationProvider.fixes(),
            locationProvider.compassHeading(),
        ) { fix, heading -> PuckMarker(fix.position, fix.accuracyM, heading) }
            .collect { puck = it }
    }

    // Sin ruta todavía (destino vacío): centrar una vez en la ubicación en vez de mostrar el mundo entero.
    LaunchedEffect(puck?.position, state.routesOnMap) {
        val p = puck
        if (!fitted && !centeredOnUser && !userMoved && p != null && state.routesOnMap.isEmpty()) {
            centeredOnUser = true
            mapState.moveTo(p.position, 15.0, animate = false)
        }
    }

    LaunchedEffect(state.routesOnMap) {
        if (!fitted && state.routesOnMap.isNotEmpty()) {
            fitted = true
            fitBounds(state.routesOnMap)?.let { mapState.fit(it) }
        }
    }

    // Transporte: encuadre a la opción que se ve (la más rápida o la abierta) cada vez que cambia; al salir de la
    // pestaña, otra vez a la ruta del modo elegido.
    LaunchedEffect(state.mapFitKey) {
        if (state.mapFitKey != null || fitted) {
            fitBounds(state.routesOnMap)?.let {
                fitted = true
                centeredOnUser = false
                mapState.fit(it)
            }
        }
    }
    if (state.transit.detail != null && state.transitSelected) {
        BackHandler { onEvent(PlannerEvent.TransitDetailClosed) }
    }

    Box(modifier = Modifier.fillMaxSize().background(NColors.negro)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxWidth().background(NColors.negro).statusBarsPadding().padding(top = 8.dp, bottom = 8.dp)) {
                OriginDestinationCard(
                    originLabel = state.origin?.name ?: stringResource(com.nothingmaps.core.ui.R.string.your_location),
                    destinationLabel = state.destination?.name ?: stringResource(R.string.planner_choose_destination),
                    onOriginClick = { onEvent(PlannerEvent.OriginClicked) },
                    onDestinationClick = { onEvent(PlannerEvent.DestinationClicked) },
                    onSwapClick = { onEvent(PlannerEvent.Swap) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                ModeTabs(
                    tabs = state.tabs,
                    selected = state.mode,
                    onSelected = { onEvent(PlannerEvent.ModeSelected(it)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    // Cuarta pestaña: transporte público (no es un TravelMode: sin navegación guiada).
                    transitTab = state.transitTab,
                    transitSelected = state.transitSelected,
                    onTransitSelected = { onEvent(PlannerEvent.TransitSelected) },
                )
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Con transporte, la hoja (lista o detalle) se desplaza dentro y deja ver al menos el 40 % del mapa.
                val transitSheetMax = maxHeight * 0.6f
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        NothingMap(
                            state = mapState,
                            modifier = Modifier.fillMaxSize(),
                            routes = state.routesOnMap,
                            markers = MapMarkers(
                                puck = puck,
                                destination = state.destination?.position,
                                destinationDraggable = true,
                                // Marcadores propios y guardados también en el planificador (§4, D-45; sin crear nuevos).
                                userMarkers = state.userMarkers,
                                savedPins = state.savedPins,
                            ),
                            onRouteClick = { onEvent(PlannerEvent.AlternativeChosen) },
                            onPoiClick = { poi -> onEvent(PlannerEvent.PoiTapped(poi)) },
                            onDestinationDragged = { p -> onEvent(PlannerEvent.DestinationDragged(p)) },
                            onUserGesture = { userMoved = true; centeredOnUser = false },
                            onUserMarkerClick = { id -> onEvent(PlannerEvent.UserMarkerTapped(id)) },
                            onSavedPlaceClick = { placeId -> onEvent(PlannerEvent.SavedPinTapped(placeId)) },
                        )
                        state.toast?.let { toast ->
                            UndoPill(
                                undo = toast.ui,
                                onActionClick = { onEvent(PlannerEvent.ToastActionClicked) },
                                modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
                            )
                        }
                        NFab(
                            icon = NIcons.ubicar,
                            contentDescription = stringResource(R.string.planner_my_location_cd),
                            onClick = {
                                val p = puck
                                if (p != null) {
                                    if (!centeredOnUser) {
                                        mapState.moveTo(p.position, 16.5)
                                        centeredOnUser = true
                                    } else {
                                        fitBounds(state.routesOnMap)?.let { mapState.fit(it) }
                                        centeredOnUser = false
                                    }
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                        )
                        if (state.offline) {
                            Row(
                                modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)
                                    .background(NColors.g11, com.nothingmaps.core.ui.theme.NShapes.pill)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painter = painterResource(NIcons.aviso), contentDescription = null, tint = NColors.amarillo)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.planner_offline), color = NColors.g95)
                            }
                        } else if (state.error != null) {
                            // Fallo de cálculo (o de ubicación) fuera de la caída de conexión: mismo aviso g95 +
                            // icono `aviso` amarillo (§3.3), con «Reintentar» (PlannerEvent.Retry).
                            Row(
                                modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)
                                    .background(NColors.g11, com.nothingmaps.core.ui.theme.NShapes.pill)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painter = painterResource(NIcons.aviso), contentDescription = null, tint = NColors.amarillo)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(state.error, color = NColors.g95)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.planner_retry),
                                    color = NColors.rojo,
                                    modifier = Modifier.clickable { onEvent(PlannerEvent.Retry) },
                                )
                            }
                        }
                    }

                    if (state.transitSelected) {
                        TransitSheet(
                            ui = state.transit,
                            hasEndpoints = state.origin != null && state.destination != null,
                            onEvent = onEvent,
                            modifier = Modifier
                                .fillMaxWidth()
                                // Mínimo para que el mapa no dé saltos entre «cargando», la lista y el detalle.
                                .heightIn(min = minOf(TRANSIT_SHEET_MIN, transitSheetMax), max = transitSheetMax)
                                .background(NColors.g11)
                                .navigationBarsPadding()
                                .padding(top = 8.dp, start = 4.dp, end = 4.dp),
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth().background(NColors.g11).padding(16.dp)) {
                            RouteSheetHeader(minutesLabel = state.header?.minutes ?: "—", mode = state.mode, meta = state.meta)
                            Spacer(modifier = Modifier.height(12.dp))
                            when (state.mode) {
                                TravelMode.COCHE -> state.alternative?.let {
                                    AlternativeRow(mode = state.mode, alternative = it, onChoose = { onEvent(PlannerEvent.AlternativeChosen) })
                                }
                                TravelMode.PIE -> {
                                    FirstSteps(steps = state.firstSteps)
                                    RouteTagsRow(tags = state.tags)
                                }
                                TravelMode.BICI -> state.elevation?.let { ElevationBlock(elevation = it) }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
                                NButton(
                                    text = stringResource(R.string.planner_start),
                                    onClick = { onEvent(PlannerEvent.StartClicked) },
                                    icon = NIcons.navegar,
                                    enabled = state.canStart,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                // Estrella del destino (G.9): 48 dp a la izquierda de «Pasos»; rellena y amarilla si está
                                // guardado. Oculta si no se puede guardar (sin destino o destino = mi ubicación).
                                state.destinationSaved?.let { saved ->
                                    NIconButton(
                                        icon = if (saved) NIcons.estrellaLlena else NIcons.estrella,
                                        contentDescription = stringResource(
                                            if (saved) R.string.planner_unsave_destination_cd else R.string.planner_save_destination_cd,
                                        ),
                                        onClick = { onEvent(PlannerEvent.SaveDestinationClicked) },
                                        size = 48.dp,
                                        background = NColors.g11,
                                        tint = if (saved) NColors.amarillo else NColors.g95,
                                        modifier = Modifier.border(1.dp, NColors.g28, CircleShape),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                NButton(
                                    text = stringResource(R.string.planner_steps),
                                    onClick = { onEvent(PlannerEvent.StepsClicked) },
                                    variant = NButtonVariant.SECONDARY,
                                    enabled = state.canStart,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hoja «Guardar en» (desde «CAMBIAR»): misma pieza que la ficha del lugar (SaveToListSheet, G.5).
        state.saveTargets?.let { targets ->
            BackHandler { onEvent(PlannerEvent.SaveSheetDismissed) }
            SaveSheetOverlay(
                targets = targets,
                onEvent = onEvent,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (state.newListDialog) {
            BackHandler { onEvent(PlannerEvent.NewListDismissed) }
            NewListOverlay(
                onConfirm = { onEvent(PlannerEvent.NewList(it)) },
                onDismiss = { onEvent(PlannerEvent.NewListDismissed) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun SaveTargets.toUi() = SaveTargetsUi(
    lists = lists.map { SaveListRowUi(it.id, it.name, it.id in checked) },
    homeChecked = home,
    workChecked = work,
)

@Composable
private fun SaveSheetOverlay(targets: SaveTargets, onEvent: (PlannerEvent) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NColors.negro.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    onEvent(PlannerEvent.SaveSheetDismissed)
                },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .navigationBarsPadding()
                .padding(top = 20.dp),
        ) {
            Text(
                text = stringResource(com.nothingmaps.core.ui.R.string.saved_save_in),
                style = NTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                color = NColors.g95,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            SaveToListSheet(
                target = targets.toUi(),
                onToggleHome = { onEvent(PlannerEvent.SpecialToggled(SpecialPlace.CASA)) },
                onToggleWork = { onEvent(PlannerEvent.SpecialToggled(SpecialPlace.TRABAJO)) },
                onToggleList = { onEvent(PlannerEvent.ListToggled(it)) },
                onNewList = { onEvent(PlannerEvent.NewListClicked) },
                onConfirm = { onEvent(PlannerEvent.ListsConfirmed) },
            )
        }
    }
}

/** Nombre de «+ Nueva lista»: campo con cursor rojo (mismo patrón que MarkerEditor/NSearchBar), Cancelar y Guardar. */
@Composable
private fun NewListOverlay(onConfirm: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier = modifier
            .background(NColors.negro.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp),
        ) {
            Text(
                text = stringResource(com.nothingmaps.core.ui.R.string.saved_new_list),
                style = NTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                color = NColors.g95,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(NShapes.button)
                    .background(NColors.negro, NShapes.button)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) {
                    Text(stringResource(R.string.planner_new_list_hint), style = NTheme.typography.body, color = NColors.g57)
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_LIST_NAME) },
                    textStyle = NTheme.typography.body.copy(color = NColors.g95),
                    singleLine = true,
                    cursorBrush = SolidColor(NColors.rojo),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_cancel),
                    onClick = onDismiss,
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onClick = { onConfirm(name) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private const val MAX_LIST_NAME = 40
private val TRANSIT_SHEET_MIN = 220.dp

private fun fitBounds(routes: List<com.nothingmaps.core.map.RouteDisplay>): BoundingBox? {
    val points = routes.flatMap { it.geometry }
    if (points.isEmpty()) return null
    return BoundingBox(
        south = points.minOf { it.lat }, west = points.minOf { it.lon },
        north = points.maxOf { it.lat }, east = points.maxOf { it.lon },
    )
}
