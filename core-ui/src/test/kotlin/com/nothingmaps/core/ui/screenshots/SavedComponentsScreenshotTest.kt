package com.nothingmaps.core.ui.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.saved.LongPressSheetContent
import com.nothingmaps.core.ui.components.saved.MarkerEditor
import com.nothingmaps.core.ui.components.saved.MarkerIconGrid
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura de `components/saved/` (G.5, `docs/plan-guardados.md` §6) a 412 dp de ancho (D-14), con
 * los mismos textos de `maquetas/10_guardados.png` (Casa, Café Plaza, Vuelta al río…) para poder
 * comparar lado a lado. NOTA: este fichero no se ha ejecutado en este encargo (sin Gradle, cerrojo
 * del integrador): hace falta `recordRoborazziDebug` la primera vez para grabar el PNG base en
 * `src/test/screenshots/`, y luego `verifyRoborazziDebug` en cada cambio.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h920dp-420dpi", sdk = [34])
class SavedComponentsScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(
        fileName: String,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            NothingTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .background(NColors.negro)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    content()
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    @Test
    fun placesAndTabs() = capture("saved_places_and_tabs.png") {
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
        SpecialPlaceRow(
            kind = SpecialPlace.CASA,
            card = SpecialCardUi(
                kind = SpecialPlace.CASA, placeId = "geo:37.15240,-1.89450",
                name = "Casa", address = "Calle Murcia, 14", timeLabel = "7 MIN", timeMode = TravelMode.PIE,
            ),
            onClick = {},
            onDirections = {},
        )
        SavedPlaceCard(
            place = SavedPlaceCardUi(
                placeId = "osm:N1", position = LatLng(37.1524, -1.8945), name = "Café Plaza",
                address = "Plaza Mayor · Casco antiguo", category = PoiCategory.CAFE,
                timeLabel = "13 MIN", timeMode = TravelMode.PIE, isFavorite = true,
            ),
            onClick = {},
            onDirections = {},
        )
        SavedRouteRow(
            route = SavedRouteRowUi(tripId = "1", mode = TravelMode.BICI, title = "Vuelta al río", statsLabel = "6,4 km · 28 min · +40 m"),
            onClick = {},
        )
        MarkerRow(
            marker = MarkerRowUi(id = "1", icon = MarkerIcon.BARCO, name = "Casa de Juan", address = "Calle Murcia, 14"),
            onClick = {},
        )
    }

    @Test
    fun longPressAndMarkerSheets() = capture("saved_sheets.png") {
        // Criterio de aceptación de G.5: los DOS botones visibles a la vez a 412 dp de ancho.
        LongPressSheetContent(
            address = "Calle Las Tiendas, 12",
            distanceLabel = "180 m",
            onDirections = {},
            onPutMarker = {},
        )
        MarkerIconGrid(selected = MarkerIcon.CORAZON, onSelect = {})
        MarkerEditor(
            selectedIcon = MarkerIcon.CORAZON,
            onIconSelected = {},
            name = "Casa de Juan",
            onNameChange = {},
            onSave = {},
            onCancel = {},
        )
        MarkerSheetContent(
            icon = MarkerIcon.BARCO,
            name = "Casa de Juan",
            address = "Calle Murcia, 14",
            onDirections = {},
            onEdit = {},
            onDelete = {},
        )
        PlaceSheetHeader(
            title = "Castillo del Cerro",
            subtitle = "Monumento · Cerro Alto",
            distance = "1,2 km",
            onDirections = {},
            onStarClick = {},
        )
        UndoPill(undo = UndoUi(message = "Marcador borrado", actionLabel = "DESHACER"), onActionClick = {})
        SaveToListSheet(
            target = SaveTargetsUi(
                lists = listOf(
                    SaveListRowUi(id = 1, name = "Favoritos", checked = true),
                    SaveListRowUi(id = 2, name = "Quiero ir", checked = false),
                ),
                homeChecked = false,
                workChecked = false,
            ),
            onToggleHome = {},
            onToggleWork = {},
            onToggleList = {},
            onNewList = {},
            onConfirm = {},
        )
    }
}
