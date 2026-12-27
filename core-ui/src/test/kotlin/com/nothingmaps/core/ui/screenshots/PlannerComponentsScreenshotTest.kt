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
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.composite.NBottomBar
import com.nothingmaps.core.ui.components.composite.NBottomBarItem
import com.nothingmaps.core.ui.components.composite.NSearchBar
import com.nothingmaps.core.ui.components.composite.NSearchBarMode
import com.nothingmaps.core.ui.components.composite.SuggestionRow
import com.nothingmaps.core.ui.components.composite.routes.AlternativeRow
import com.nothingmaps.core.ui.components.composite.routes.ElevationBlock
import com.nothingmaps.core.ui.components.composite.routes.FirstSteps
import com.nothingmaps.core.ui.components.composite.routes.ModeTabs
import com.nothingmaps.core.ui.components.composite.routes.OriginDestinationCard
import com.nothingmaps.core.ui.components.composite.routes.RouteSheetHeader
import com.nothingmaps.core.ui.components.composite.routes.RouteTagsRow
import com.nothingmaps.core.ui.components.composite.routes.StepsList
import com.nothingmaps.core.ui.components.composite.routes.SummaryCard
import com.nothingmaps.core.ui.components.viz.DotBar
import com.nothingmaps.core.ui.components.viz.DotMatrixManeuver
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.AlternativeUi
import com.nothingmaps.core.ui.model.ElevationUi
import com.nothingmaps.core.ui.model.ModeTabUi
import com.nothingmaps.core.ui.model.RouteTagUi
import com.nothingmaps.core.ui.model.StepUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura de `components/viz/`, `components/composite/` y `components/composite/routes/`
 * (T1.3, T1.4a parcial, T1.4b) con los datos de las maquetas 02, 04–06 y 09, en dos imágenes
 * (D-14, `w412dp-h920dp-420dpi`), como pide el encargo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h920dp-420dpi", sdk = [34])
class PlannerComponentsScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(
        fileName: String,
        background: androidx.compose.ui.graphics.Color = NColors.negro,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            NothingTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .background(background)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    content()
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    private val sampleHeights = List(47) { i -> 40f + 30f * kotlin.math.sin(i / 6f) + i * 1.6f }

    @Test
    fun vizAndSearch() = capture("planner_viz_and_search.png") {
        RouteLineSample(mode = TravelMode.COCHE)
        RouteLineSample(mode = TravelMode.PIE)
        RouteLineSample(mode = TravelMode.BICI)
        RouteLineSample(mode = TravelMode.COCHE, alt = true)
        DotMatrixManeuver(kind = ManeuverKind.DERECHA, size = 68.dp)
        DotMatrixManeuver(kind = ManeuverKind.ROTONDA, size = 48.dp)
        DotBar(heights = sampleHeights)
        NSearchBar(mode = NSearchBarMode.FLOATING)
        NSearchBar(mode = NSearchBarMode.EDITABLE, query = "Castillo")
        SuggestionRow(
            icon = NIcons.estrellaLlena,
            iconTint = NColors.amarillo,
            title = "Castillo del Cerro",
            matchRanges = listOf(0..7),
            subtitle = "Monumento · Cerro Alto",
            distance = "1,2 km",
            onClick = {},
        )
        NBottomBar(
            items = listOf(
                NBottomBarItem(NIcons.mapa, "Explorar"),
                NBottomBarItem(NIcons.ruta, "Rutas"),
                NBottomBarItem(NIcons.estrella, "Guardados"),
                NBottomBarItem(NIcons.usuario, "Tú"),
            ),
            selectedIndex = 0,
            onSelected = {},
        )
    }

    @Test
    fun plannerSheet() = capture("planner_sheet.png") {
        OriginDestinationCard(
            originLabel = "Tu ubicación",
            destinationLabel = "Castillo del Cerro",
            onOriginClick = {},
            onDestinationClick = {},
            onSwapClick = {},
        )
        ModeTabs(
            tabs = mapOf(
                TravelMode.COCHE to ModeTabUi("12 min"),
                TravelMode.PIE to ModeTabUi(null),
                TravelMode.BICI to ModeTabUi("18 min"),
            ),
            selected = TravelMode.COCHE,
            onSelected = {},
        )
        RouteSheetHeader(
            minutesLabel = "24",
            mode = TravelMode.COCHE,
            meta = "1,5 km · Llegada 10:27 · Tráfico fluido",
        )
        AlternativeRow(
            mode = TravelMode.COCHE,
            alternative = AlternativeUi(timeLabel = "4 min", distanceLabel = "2,1 km"),
            onChoose = {},
        )
        FirstSteps(
            steps = listOf(
                StepUi(ManeuverKind.RECTO, "Continúa recto por Calle Cantarranas", "120 m"),
                StepUi(ManeuverKind.IZQUIERDA, "Gira a la izquierda por Cuesta del Castillo", "80 m"),
            ),
        )
        RouteTagsRow(
            tags = listOf(
                RouteTagUi("Sendero 490 m", NIcons.monte),
                RouteTagUi("Escaleras", NIcons.escaleras),
                RouteTagUi("Sombra parcial"),
            ),
        )
        ElevationBlock(
            elevation = ElevationUi(
                heights = sampleHeights,
                minLabel = "9",
                maxLabel = "117",
                gainLabel = "+312",
                lossLabel = "-198",
                maxGradeLabel = "9%",
                bikeLaneKmLabel = "2,4",
            ),
        )
        SummaryCard(items = listOf("28" to "MIN", "1,5" to "KM", "+108" to "M", "10:52" to "LLEGADA"))
        StepsList(
            steps = listOf(
                StepUi(ManeuverKind.RECTO, "Sal por Calle Real", "60 m"),
                StepUi(ManeuverKind.IZQUIERDA, "Gira a la izquierda por Calle Cantarranas", "120 m"),
                StepUi(ManeuverKind.LLEGADA, "Has llegado", "0 m"),
            ),
        )
    }
}
