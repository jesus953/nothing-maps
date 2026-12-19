package com.nothingmaps.core.ui.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.saved.LongPressSheetContent
import com.nothingmaps.core.ui.components.saved.MarkerEditor
import com.nothingmaps.core.ui.components.saved.MarkerRow
import com.nothingmaps.core.ui.components.saved.MarkerSheetContent
import com.nothingmaps.core.ui.components.saved.PlaceSheetHeader
import com.nothingmaps.core.ui.components.saved.SaveToListSheet
import com.nothingmaps.core.ui.components.saved.SavedPlaceCard
import com.nothingmaps.core.ui.components.saved.SavedRouteRow
import com.nothingmaps.core.ui.components.saved.SavedTabsRow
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
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Galería de depuración de los componentes de Guardados y marcadores propios (G.5, `debug/components`
 * de brief §13.1). No existía ninguna galería en el repositorio (ni una pantalla `/debug/components`,
 * ni `ComponentsDest` en `core-model/…/nav/Destinations.kt`: solo un comentario `// F8: …  Debug:
 * ComponentsDest`): esta es la primera pieza, solo con los componentes nuevos de este encargo — un
 * `@Preview` de un `Composable` normal de `:core-ui`, sin depender de navegación ni de `:app` para no
 * tocar ficheros fuera de este encargo. Compararla con `maquetas/10_guardados.png` y `11_ajustes.png`.
 * Cuando exista una galería general (T1.1/§13.1), esta lista se puede fusionar con la suya.
 */
@Composable
fun SavedComponentGallery(modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxSize().background(NColors.negro)) {
        item { NSectionHeader(title = "MarkerIconGrid") }
        item {
            var icon by remember { mutableStateOf(MarkerIcon.PUNTO) }
            com.nothingmaps.core.ui.components.saved.MarkerIconGrid(
                selected = icon, onSelect = { icon = it }, modifier = Modifier.padding(16.dp),
            )
        }
        item { NSectionHeader(title = "MarkerEditor") }
        item {
            var icon by remember { mutableStateOf(MarkerIcon.PUNTO) }
            var name by remember { mutableStateOf("") }
            MarkerEditor(
                selectedIcon = icon, onIconSelected = { icon = it },
                name = name, onNameChange = { name = it },
                onSave = {}, onCancel = {},
            )
        }
        item { NSectionHeader(title = "LongPressSheetContent") }
        item {
            LongPressSheetContent(address = "Calle Las Tiendas, 12", distanceLabel = "180 m", onDirections = {}, onPutMarker = {})
        }
        item { NSectionHeader(title = "MarkerSheetContent") }
        item {
            MarkerSheetContent(icon = MarkerIcon.BARCO, name = "Casa de Juan", address = "Calle Murcia, 14", onDirections = {}, onEdit = {}, onDelete = {})
        }
        item { NSectionHeader(title = "PlaceSheetHeader") }
        item {
            PlaceSheetHeader(title = "Castillo del Cerro", subtitle = "Monumento · Cerro Alto", distance = "1,2 km", onDirections = {}, onStarClick = {})
        }
        item { NSectionHeader(title = "SavedTabsRow") }
        item {
            SavedTabsRow(
                tabs = listOf(
                    SavedTabUi(label = "Favoritos", count = 4, icon = NIcons.estrellaLlena),
                    SavedTabUi(label = "Quiero ir", count = 7, icon = NIcons.bandera),
                    SavedTabUi(label = "Rutas", count = 3, icon = NIcons.ruta),
                    SavedTabUi(label = "Marcadores", count = 5, icon = NIcons.marcador),
                ),
                selectedIndex = 0,
                onSelected = {},
            )
        }
        item { NSectionHeader(title = "SpecialPlaceRow") }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                SpecialPlaceRow(
                    kind = SpecialPlace.CASA,
                    card = SpecialCardUi(kind = SpecialPlace.CASA, placeId = "geo:1", name = "Casa", address = "Calle Murcia, 14", timeLabel = "7 MIN", timeMode = TravelMode.PIE),
                    onClick = {}, onDirections = {},
                )
            }
        }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                SpecialPlaceRow(kind = SpecialPlace.TRABAJO, card = null, onClick = {})
            }
        }
        item { NSectionHeader(title = "SavedPlaceCard") }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                SavedPlaceCard(
                    place = SavedPlaceCardUi(
                        placeId = "osm:N1", position = LatLng(37.1524, -1.8945), name = "Café Plaza",
                        address = "Plaza Mayor · Casco antiguo", category = PoiCategory.CAFE,
                        timeLabel = "13 MIN", timeMode = TravelMode.PIE, isFavorite = true,
                    ),
                    onClick = {}, onDirections = {},
                )
            }
        }
        item { NSectionHeader(title = "MarkerRow") }
        item { MarkerRow(marker = MarkerRowUi(id = "1", icon = MarkerIcon.BARCO, name = "Casa de Juan", address = "Calle Murcia, 14"), onClick = {}) }
        item { NSectionHeader(title = "SavedRouteRow") }
        item { SavedRouteRow(route = SavedRouteRowUi(tripId = "1", mode = TravelMode.BICI, title = "Vuelta al río", statsLabel = "6,4 km · 28 min · +40 m"), onClick = {}) }
        item { NSectionHeader(title = "UndoPill") }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                UndoPill(undo = UndoUi(message = "Marcador borrado", actionLabel = "DESHACER"), onActionClick = {})
            }
        }
        item { NSectionHeader(title = "SaveToListSheet") }
        item {
            SaveToListSheet(
                target = SaveTargetsUi(
                    lists = listOf(
                        SaveListRowUi(id = 1, name = "Favoritos", checked = true),
                        SaveListRowUi(id = 2, name = "Quiero ir", checked = false),
                    ),
                    homeChecked = false,
                    workChecked = false,
                ),
                onToggleHome = {}, onToggleWork = {}, onToggleList = {}, onNewList = {}, onConfirm = {},
            )
        }
    }
}

@Preview(name = "Galería — Guardados y marcadores", widthDp = 412, heightDp = 3200, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedComponentGalleryPreview() {
    NothingTheme { SavedComponentGallery() }
}
