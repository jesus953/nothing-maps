package com.nothingmaps.feature.saved.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.domain.saved.SavedTab
import com.nothingmaps.core.map.thumbnail.MapThumbnail
import com.nothingmaps.core.map.thumbnail.MapThumbnailProvider
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.basic.NSheet
import com.nothingmaps.core.ui.components.basic.NSheetState
import com.nothingmaps.core.ui.components.composite.NBottomBar
import com.nothingmaps.core.ui.components.composite.NBottomBarItem
import com.nothingmaps.core.ui.components.saved.MarkerRow
import com.nothingmaps.core.ui.components.saved.SaveToListSheet
import com.nothingmaps.core.ui.components.saved.SavedPlaceCard
import com.nothingmaps.core.ui.components.saved.SavedRouteRow
import com.nothingmaps.core.ui.components.saved.SpecialPlaceRow
import com.nothingmaps.core.ui.components.saved.UndoPill
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.MarkerRowUi
import com.nothingmaps.core.ui.model.SaveListRowUi
import com.nothingmaps.core.ui.model.SaveTargetsUi
import com.nothingmaps.core.ui.model.SavedPlaceCardUi
import com.nothingmaps.core.ui.model.SavedRouteRowUi
import com.nothingmaps.core.ui.model.SavedTabUi
import com.nothingmaps.core.ui.model.SpecialCardUi
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.feature.saved.R

private const val MAX_LIST_NAME = 40

/**
 * Pantalla Guardados (brief §9.8, maqueta `10_guardados.png`, G.10). Solo pinta [state] y emite
 * [SavedEvent]: la lógica (contadores, tiempos, Casa/Trabajo, rutas guardadas + historial) vive en
 * [SavedViewModel] (G.8). Simplificación del coordinador para esta entrega (como en Explorar, D-46):
 * tocar una tarjeta de lugar o una fila de marcador va **directo al planificador** (no centra el mapa
 * de Explorar todavía) y tocar una ruta abre su resumen (`TripDest`). «Borrar con deshacer» solo en
 * «RUTAS GUARDADAS»/«HISTORIAL» (pulsación larga, mismo patrón que la pestaña «Rutas» de grabar).
 */
@Composable
fun SavedScreen(
    state: SavedUiState,
    onEvent: (SavedEvent) -> Unit,
    modifier: Modifier = Modifier,
    thumbnailProvider: MapThumbnailProvider? = null,
    onExplore: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var routeMenuFor by remember { mutableStateOf<SavedRouteRowUi?>(null) }
    var placeMenuFor by remember { mutableStateOf<PlaceMenuTarget?>(null) }
    var markerMenuFor by remember { mutableStateOf<MarkerRowUi?>(null) }
    var saveTargetsNewList by remember { mutableStateOf(false) }

    val isFavoritos = state.selected == SavedTab.Lista(SavedListIds.FAVORITOS)
    val isRutas = state.selected == SavedTab.Rutas
    val isMarcadores = state.selected == SavedTab.Marcadores
    val selectedTabIndex = state.tabs.indexOfFirst { it.tab == state.selected }.coerceAtLeast(0)

    fun openDirections(placeId: String) = onEvent(SavedEvent.DirectionsClicked(placeId))

    Box(modifier = modifier.fillMaxSize().background(NColors.negro)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.saved_title),
                    style = NTheme.typography.title,
                    color = NColors.g95,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    NIconButton(
                        icon = NIcons.mas,
                        contentDescription = stringResource(R.string.cd_saved_menu),
                        onClick = { menuExpanded = true },
                    )
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(com.nothingmaps.core.ui.R.string.saved_new_list)) },
                            onClick = { menuExpanded = false; onEvent(SavedEvent.NewListClicked) },
                        )
                    }
                }
            }

            SavedTabsRowWithIcons(
                tabs = state.tabs,
                selectedIndex = selectedTabIndex,
                onSelected = { index -> state.tabs.getOrNull(index)?.let { onEvent(SavedEvent.TabSelected(it.tab)) } },
                modifier = Modifier.padding(top = 4.dp),
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize().weight(1f),
                contentPadding = PaddingValues(top = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (isFavoritos) {
                    item(key = "home") {
                        SpecialPlaceRow(
                            kind = SpecialPlace.CASA,
                            card = state.home,
                            onClick = { onSpecialClicked(state.home, SpecialPlace.CASA, onEvent) },
                            onDirections = { state.home?.let { openDirections(it.placeId) } },
                            thumbnail = { PlaceThumbnail(state.home?.position, thumbnailProvider) },
                            onLongClick = { state.home?.let { placeMenuFor = PlaceMenuTarget(it.placeId, it.name, canRemove = false) } },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    item(key = "work") {
                        SpecialPlaceRow(
                            kind = SpecialPlace.TRABAJO,
                            card = state.work,
                            onClick = { onSpecialClicked(state.work, SpecialPlace.TRABAJO, onEvent) },
                            onDirections = { state.work?.let { openDirections(it.placeId) } },
                            thumbnail = { PlaceThumbnail(state.work?.position, thumbnailProvider) },
                            onLongClick = { state.work?.let { placeMenuFor = PlaceMenuTarget(it.placeId, it.name, canRemove = false) } },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                if (!isRutas && !isMarcadores) {
                    if (state.places.isEmpty()) {
                        item(key = "empty_places") {
                            EmptyStateText(stringResource(com.nothingmaps.core.ui.R.string.saved_empty_places))
                        }
                    } else {
                        items(state.places, key = { "place_${it.placeId}" }) { place ->
                            SavedPlaceCard(
                                place = place,
                                onClick = { openDirections(place.placeId) },
                                onDirections = { openDirections(place.placeId) },
                                thumbnail = { PlaceThumbnail(place.position, thumbnailProvider) },
                                onLongClick = {
                                    placeMenuFor = PlaceMenuTarget(place.placeId, place.name, canRemove = state.selected is SavedTab.Lista)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }

                if (isMarcadores) {
                    if (state.markers.isEmpty()) {
                        item(key = "empty_markers") {
                            EmptyStateText(stringResource(com.nothingmaps.core.ui.R.string.saved_empty_markers))
                        }
                    } else {
                        items(state.markers, key = { "marker_${it.id}" }) { marker ->
                            MarkerRow(
                                marker = marker,
                                onClick = { onEvent(SavedEvent.MarkerDirections(marker.id)) },
                                onLongClick = { markerMenuFor = marker },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }

                if ((isFavoritos || isRutas) && state.savedRoutes.isNotEmpty()) {
                    item(key = "header_saved_routes") {
                        NSectionHeader(
                            title = stringResource(com.nothingmaps.core.ui.R.string.saved_section_routes),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    items(state.savedRoutes, key = { "sroute_${it.tripId}" }) { route ->
                        SavedRouteRow(
                            route = route,
                            onClick = { onEvent(SavedEvent.RouteClicked(route.tripId)) },
                            onLongClick = { routeMenuFor = route },
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }

                if (isRutas) {
                    item(key = "header_history") {
                        NSectionHeader(
                            title = stringResource(com.nothingmaps.core.ui.R.string.saved_section_history),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    if (state.history.isEmpty()) {
                        item(key = "empty_routes") {
                            EmptyStateText(stringResource(R.string.saved_empty_routes))
                        }
                    } else {
                        items(state.history, key = { "history_${it.tripId}" }) { route ->
                            SavedRouteRow(
                                route = route,
                                onClick = { onEvent(SavedEvent.RouteClicked(route.tripId)) },
                                onLongClick = { routeMenuFor = route },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }

        NBottomBar(
            items = listOf(
                NBottomBarItem(NIcons.mapa, stringResource(com.nothingmaps.core.ui.R.string.tab_explorar)),
                NBottomBarItem(NIcons.ruta, stringResource(com.nothingmaps.core.ui.R.string.tab_rutas)),
                NBottomBarItem(NIcons.estrella, stringResource(com.nothingmaps.core.ui.R.string.tab_guardados)),
                NBottomBarItem(NIcons.usuario, stringResource(com.nothingmaps.core.ui.R.string.tab_tu)),
            ),
            selectedIndex = 2,
            onSelected = { index ->
                when (index) {
                    0 -> onEvent(SavedEvent.ExploreTabClicked)
                    1 -> onEvent(SavedEvent.RoutesTabClicked)
                    3 -> onEvent(SavedEvent.SettingsTabClicked)
                }
            },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
        )

        state.undo?.let { undo ->
            UndoPill(
                undo = undo,
                onActionClick = { onEvent(SavedEvent.UndoClicked) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp),
            )
        }

        routeMenuFor?.let { route ->
            BackHandler { routeMenuFor = null }
            Scrim(onDismiss = { routeMenuFor = null })
            NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = ROUTE_MENU_HEIGHT,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                RouteMenuContent(
                    route = route,
                    onRename = {
                        onEvent(SavedEvent.RouteRenameClicked(route.tripId, route.title))
                        routeMenuFor = null
                    },
                    onDelete = {
                        onEvent(SavedEvent.RouteDeleted(route.tripId))
                        routeMenuFor = null
                    },
                )
            }
        }

        placeMenuFor?.let { place ->
            BackHandler { placeMenuFor = null }
            Scrim(onDismiss = { placeMenuFor = null })
            NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = if (place.canRemove) PLACE_MENU_HEIGHT + MENU_BUTTON_STEP else PLACE_MENU_HEIGHT,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                PlaceMenuContent(
                    name = place.name,
                    canRemove = place.canRemove,
                    onRename = {
                        placeMenuFor = null
                        onEvent(SavedEvent.PlaceRenameClicked(place.placeId))
                    },
                    onShowOnMap = {
                        placeMenuFor = null
                        onEvent(SavedEvent.PlaceClicked(place.placeId))
                    },
                    onSaveIn = {
                        placeMenuFor = null
                        onEvent(SavedEvent.PlaceMenu(place.placeId))
                    },
                    onRemove = {
                        placeMenuFor = null
                        onEvent(SavedEvent.RemoveFromList(place.placeId))
                    },
                )
            }
        }

        markerMenuFor?.let { marker ->
            BackHandler { markerMenuFor = null }
            Scrim(onDismiss = { markerMenuFor = null })
            NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = PLACE_MENU_HEIGHT - MENU_BUTTON_STEP,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                MarkerMenuContent(
                    name = marker.name,
                    onRename = {
                        markerMenuFor = null
                        onEvent(SavedEvent.MarkerRenameClicked(marker.id))
                    },
                    onShowOnMap = {
                        markerMenuFor = null
                        onEvent(SavedEvent.MarkerClicked(marker.id))
                    },
                )
            }
        }

        state.saveTargets?.let { targets ->
            BackHandler { onEvent(SavedEvent.SaveTargetsDismissed) }
            Scrim(onDismiss = { onEvent(SavedEvent.SaveTargetsDismissed) })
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
                    onToggleHome = { onEvent(SavedEvent.SpecialToggled(SpecialPlace.CASA)) },
                    onToggleWork = { onEvent(SavedEvent.SpecialToggled(SpecialPlace.TRABAJO)) },
                    onToggleList = { onEvent(SavedEvent.ListToggled(it)) },
                    onNewList = { saveTargetsNewList = true },
                    onConfirm = { onEvent(SavedEvent.SaveTargetsConfirmed) },
                )
            }
        }

        if (saveTargetsNewList) {
            BackHandler { saveTargetsNewList = false }
            TextPromptOverlay(
                title = stringResource(com.nothingmaps.core.ui.R.string.saved_new_list),
                hint = stringResource(R.string.saved_list_name_hint),
                confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                onConfirm = {
                    onEvent(SavedEvent.SaveTargetsNewList(it))
                    saveTargetsNewList = false
                },
                onDismiss = { saveTargetsNewList = false },
            )
        }

        when (val dialog = state.dialog) {
            is SavedDialogUi.NuevaLista -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                TextPromptOverlay(
                    title = stringResource(com.nothingmaps.core.ui.R.string.saved_new_list),
                    hint = stringResource(R.string.saved_list_name_hint),
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onConfirm = { onEvent(SavedEvent.NewListConfirmed(it)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            is SavedDialogUi.Renombrar -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                TextPromptOverlay(
                    title = stringResource(R.string.saved_rename_list),
                    hint = stringResource(R.string.saved_list_name_hint),
                    initialValue = dialog.name,
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onConfirm = { onEvent(SavedEvent.RenameList(dialog.id, it)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            is SavedDialogUi.RenombrarRuta -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                TextPromptOverlay(
                    title = stringResource(R.string.saved_rename_route),
                    hint = stringResource(R.string.saved_route_name_hint),
                    initialValue = dialog.name,
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onConfirm = { onEvent(SavedEvent.RenameRoute(dialog.tripId, it)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            is SavedDialogUi.RenombrarLugar -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                TextPromptOverlay(
                    title = stringResource(R.string.saved_rename_place),
                    hint = stringResource(R.string.saved_place_name_hint),
                    initialValue = dialog.name,
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onConfirm = { onEvent(SavedEvent.RenamePlace(dialog.placeId, it)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            is SavedDialogUi.RenombrarMarcador -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                TextPromptOverlay(
                    title = stringResource(R.string.saved_rename_place),
                    hint = stringResource(R.string.saved_marker_name_hint),
                    initialValue = dialog.name,
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onConfirm = { onEvent(SavedEvent.RenameMarker(dialog.id, it)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            is SavedDialogUi.ConfirmarBorrado -> {
                BackHandler { onEvent(SavedEvent.DialogDismissed) }
                ConfirmOverlay(
                    title = stringResource(R.string.saved_delete_list_title),
                    message = stringResource(R.string.saved_delete_list_message),
                    confirmLabel = stringResource(com.nothingmaps.core.ui.R.string.saved_delete),
                    onConfirm = { onEvent(SavedEvent.DeleteList(dialog.id)) },
                    onDismiss = { onEvent(SavedEvent.DialogDismissed) },
                )
            }
            null -> Unit
        }
    }
}

/** «Añadir casa/trabajo» cuando [card] falta; si ya está, la fila entera abre el planificador (D-46 simplificado). */
private fun onSpecialClicked(card: SpecialCardUi?, kind: SpecialPlace, onEvent: (SavedEvent) -> Unit) {
    val placeId = card?.placeId
    if (placeId != null) onEvent(SavedEvent.DirectionsClicked(placeId)) else onEvent(SavedEvent.SpecialClicked(kind))
}

/** [SavedTabsRow] resuelve el icono desde el propio [SavedTab] (D-45: Favoritos/Quiero ir/Rutas/Marcadores llevan
 *  icono fijo; una lista propia, ninguno, como en la maqueta 10) — el VM (G.8) no lo rellena en [SavedTabUi.icon]. */
@Composable
private fun SavedTabsRowWithIcons(
    tabs: List<SavedTabRowUi>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    com.nothingmaps.core.ui.components.saved.SavedTabsRow(
        tabs = tabs.map { SavedTabUi(label = it.ui.label, count = it.ui.count, icon = it.tab.pillIcon()) },
        selectedIndex = selectedIndex,
        onSelected = onSelected,
        modifier = modifier,
    )
}

private fun SavedTab.pillIcon(): Int? = when (this) {
    is SavedTab.Lista -> when (id) {
        SavedListIds.FAVORITOS -> NIcons.estrellaLlena
        SavedListIds.QUIERO_IR -> NIcons.bandera
        else -> null
    }
    SavedTab.Rutas -> NIcons.ruta
    SavedTab.Marcadores -> NIcons.marcador
}

/** Sin [MapThumbnailProvider] (Preview, Roborazzi: sin MapLibre/native bajo Robolectric) se pinta el mismo
 *  sustituto que documenta `MapThumbnail` — recuadro `g14` con el punto (disco negro r 7 + rojo r 4,6, §7.3) —
 *  sin poder llamar al `DefaultThumbnail` `internal` de `core-ui` desde otro módulo. */
@Composable
private fun PlaceThumbnail(position: LatLng?, provider: MapThumbnailProvider?) {
    if (provider != null && position != null) {
        MapThumbnail(point = position, modifier = Modifier.fillMaxSize(), provider = provider)
    } else {
        Canvas(modifier = Modifier.fillMaxSize().background(NColors.g14)) {
            drawCircle(NColors.negro, radius = 7.dp.toPx())
            drawCircle(NColors.rojo, radius = 4.6.dp.toPx())
        }
    }
}

@Composable
private fun EmptyStateText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = NTheme.typography.body2,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp),
    )
}

@Composable
private fun Scrim(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NColors.negro.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    )
}

private val ROUTE_MENU_HEIGHT = 216.dp
/** Título + 3 botones (incluye la barra de navegación); cada botón más suma [MENU_BUTTON_STEP]. */
private val PLACE_MENU_HEIGHT = 272.dp
private val MENU_BUTTON_STEP = 56.dp

/** Destino de la hoja de un lugar: una tarjeta de la lista abierta, o Casa/Trabajo ([canRemove] = false: quitarlos
 *  de Favoritos no los quita de arriba; para eso está «Guardar en»). */
private data class PlaceMenuTarget(val placeId: String, val name: String, val canRemove: Boolean)

/** Hoja de la pulsación larga en la tarjeta de un lugar guardado: verlo en el mapa (con su ficha), cambiarle el
 *  nombre, cambiar sus listas («Guardar en», también para quitarlo de Favoritos) y quitarlo de la lista abierta. */
@Composable
private fun PlaceMenuContent(
    name: String,
    canRemove: Boolean,
    onRename: () -> Unit,
    onShowOnMap: () -> Unit,
    onSaveIn: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(text = name, style = NTheme.typography.subtitle, color = NColors.g95, maxLines = 1)
        NButton(
            text = stringResource(R.string.saved_show_on_map),
            onClick = onShowOnMap,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        NButton(
            text = stringResource(R.string.saved_rename_place),
            onClick = onRename,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        NButton(
            text = stringResource(com.nothingmaps.core.ui.R.string.saved_save_in),
            onClick = onSaveIn,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        if (canRemove) {
            NButton(
                text = stringResource(R.string.saved_remove_from_list),
                onClick = onRemove,
                variant = NButtonVariant.SECONDARY,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

/** Hoja de la pulsación larga en un marcador de la pestaña Marcadores: verlo en el mapa y cambiarle el nombre
 *  (el icono se cambia desde su hoja en el mapa). */
@Composable
private fun MarkerMenuContent(name: String, onRename: () -> Unit, onShowOnMap: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(text = name, style = NTheme.typography.subtitle, color = NColors.g95, maxLines = 1)
        NButton(
            text = stringResource(R.string.saved_show_on_map),
            onClick = onShowOnMap,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        NButton(
            text = stringResource(R.string.saved_rename_place),
            onClick = onRename,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

/** Hoja de la pulsación larga en una ruta guardada o del historial (G.10, mismo criterio que la hoja del marcador:
 *  §8 no tiene papelera, «Borrar» va solo con texto): «Cambiar nombre» (como en la pestaña «Rutas», G.6) y «Borrar». */
@Composable
private fun RouteMenuContent(route: SavedRouteRowUi, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(text = route.title, style = NTheme.typography.subtitle, color = NColors.g95)
        Text(text = route.statsLabel, style = NTheme.typography.body2, modifier = Modifier.padding(top = 2.dp))
        NButton(
            text = stringResource(R.string.saved_rename_route),
            onClick = onRename,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        NButton(
            text = stringResource(com.nothingmaps.core.ui.R.string.saved_delete),
            onClick = onDelete,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

/** Nombre de una lista (nueva o al renombrar): mismo patrón que `PlannerScreen.NewListOverlay` /
 *  `RecordScreen.TripNameDialog` (campo con cursor rojo, Cancelar + Guardar). */
@Composable
private fun TextPromptOverlay(
    title: String,
    hint: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialValue: String = "",
) {
    var value by remember { mutableStateOf(TextFieldValue(initialValue, selection = TextRange(0, initialValue.length))) }
    val focusRequester = remember { FocusRequester() }
    val canConfirm = value.text.isNotBlank()
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Box(
        modifier = modifier
            .fillMaxSize()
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
            Text(text = title, style = NTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium), color = NColors.g95)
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
                if (value.text.isEmpty()) {
                    Text(text = hint, style = NTheme.typography.body, color = NColors.g57)
                }
                BasicTextField(
                    value = value,
                    onValueChange = { new -> value = if (new.text.length <= MAX_LIST_NAME) new else new.copy(text = new.text.take(MAX_LIST_NAME)) },
                    textStyle = NTheme.typography.body.copy(color = NColors.g95),
                    singleLine = true,
                    cursorBrush = SolidColor(NColors.rojo),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_cancel),
                    onClick = onDismiss,
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                NButton(text = confirmLabel, onClick = { onConfirm(value.text) }, enabled = canConfirm, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Confirmar el borrado de una lista propia (Favoritos/Quiero ir nunca llegan aquí: el VM las protege, G.8). */
@Composable
private fun ConfirmOverlay(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NColors.negro.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .border(1.dp, NColors.g20, NShapes.sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp),
        ) {
            Text(text = title, style = NTheme.typography.subtitle, color = NColors.g95)
            Text(text = message, style = NTheme.typography.body2, modifier = Modifier.padding(top = 6.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_cancel),
                    onClick = onDismiss,
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                NButton(text = confirmLabel, onClick = onConfirm, modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun SaveTargets.toUi(): SaveTargetsUi = SaveTargetsUi(
    lists = lists.map { SaveListRowUi(id = it.id, name = it.name, checked = it.id in checked) },
    homeChecked = home,
    workChecked = work,
)

/** Datos de la maqueta `10_guardados.png` (Casa, Café Plaza, Playa del Faro, Mirador; 3 rutas): la usan el
 *  `@Preview` de abajo y el capturador Roborazzi (G.10, criterio de aceptación: mismas posiciones ±2 dp). */
internal fun sampleSavedUiState(): SavedUiState = SavedUiState(
    tabs = listOf(
        SavedTabRowUi(SavedTab.Lista(SavedListIds.FAVORITOS), SavedTabUi("Favoritos", 4)),
        SavedTabRowUi(SavedTab.Lista(SavedListIds.QUIERO_IR), SavedTabUi("Quiero ir", 7)),
        SavedTabRowUi(SavedTab.Rutas, SavedTabUi("Rutas", 3)),
        SavedTabRowUi(SavedTab.Marcadores, SavedTabUi("Marcadores", 5)),
    ),
    selected = SavedTab.Lista(SavedListIds.FAVORITOS),
    home = SpecialCardUi(
        kind = SpecialPlace.CASA, placeId = "geo:40.41690,-3.70350",
        name = "Casa", address = "Calle Murcia, 14", timeLabel = "7 MIN", timeMode = TravelMode.PIE,
    ),
    places = listOf(
        SavedPlaceCardUi(
            placeId = "osm:cafe", position = LatLng(40.4169, -3.7035), name = "Café Plaza",
            address = "Plaza Mayor · Casco antiguo", category = PoiCategory.CAFE,
            timeLabel = "13 MIN", timeMode = TravelMode.PIE, isFavorite = true,
        ),
        SavedPlaceCardUi(
            placeId = "osm:playa", position = LatLng(40.42, -3.71), name = "Playa del Faro",
            address = "Barrio del Puerto", category = PoiCategory.PLAYA,
            timeLabel = "11 MIN", timeMode = TravelMode.PIE, isFavorite = true,
        ),
        SavedPlaceCardUi(
            placeId = "osm:mirador", position = LatLng(40.41, -3.69), name = "Mirador",
            address = "Cerro Alto", category = PoiCategory.MIRADOR,
            timeLabel = "32 MIN", timeMode = TravelMode.PIE, isFavorite = true,
        ),
    ),
    savedRoutes = listOf(
        SavedRouteRowUi(tripId = "t1", mode = TravelMode.BICI, title = "Vuelta al río", statsLabel = "6,4 km · 28 min · +40 m"),
        SavedRouteRowUi(tripId = "t2", mode = TravelMode.PIE, title = "Paseo del faro", statsLabel = "3,1 km · 42 min"),
        SavedRouteRowUi(tripId = "t3", mode = TravelMode.COCHE, title = "Casa – trabajo", statsLabel = "4,2 km · 9 min"),
    ),
    loading = false,
)

@Preview(name = "Guardados — Favoritos (maqueta 10)", widthDp = 412, heightDp = 920, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedScreenPreview() {
    NothingTheme { SavedScreen(state = sampleSavedUiState(), onEvent = {}) }
}

@Preview(name = "Guardados — Marcadores vacío", widthDp = 412, heightDp = 920, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedScreenEmptyMarkersPreview() {
    NothingTheme {
        SavedScreen(
            state = sampleSavedUiState().copy(
                selected = SavedTab.Marcadores,
                markers = emptyList(),
            ),
            onEvent = {},
        )
    }
}

@Preview(name = "Guardados — Rutas", widthDp = 412, heightDp = 920, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedScreenRoutesPreview() {
    NothingTheme {
        val sample = sampleSavedUiState()
        SavedScreen(
            state = sample.copy(
                selected = SavedTab.Rutas,
                home = null,
                places = emptyList(),
                history = sample.savedRoutes + SavedRouteRowUi(tripId = "t4", mode = TravelMode.BICI, title = "Ruta del 12 sep", statsLabel = "8,0 km · 34 min"),
            ),
            onEvent = {},
        )
    }
}
