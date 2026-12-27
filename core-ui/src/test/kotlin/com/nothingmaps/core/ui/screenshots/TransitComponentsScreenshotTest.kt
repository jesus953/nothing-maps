package com.nothingmaps.core.ui.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.composite.routes.ModeTabs
import com.nothingmaps.core.ui.components.composite.routes.TransitOptionRow
import com.nothingmaps.core.ui.components.composite.routes.TransitTimeline
import com.nothingmaps.core.ui.components.composite.routes.previewOptionLarga
import com.nothingmaps.core.ui.components.composite.routes.previewOptionUrbana
import com.nothingmaps.core.ui.components.composite.routes.previewTimeline
import com.nothingmaps.core.ui.model.ModeTabUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pestaña de transporte del planificador en un móvil estrecho (360 dp): cuatro pestañas con tiempos largos, opciones
 * con cadenas de 7 eslabones y nombres largos, una cancelada, y la línea de tiempo con las paradas desplegadas.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w360dp-h800dp-420dpi", sdk = [34])
class TransitComponentsScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(content: @androidx.compose.runtime.Composable () -> Unit) {
        composeRule.setContent {
            NothingTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .background(NColors.g11)
                        .padding(vertical = 16.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    content()
                }
            }
        }
    }

    @Test
    fun transitList() {
        setContent {
            ModeTabs(
                tabs = mapOf(
                    TravelMode.COCHE to ModeTabUi("1 h 5 min"),
                    TravelMode.PIE to ModeTabUi("13 h 40 min"),
                    TravelMode.BICI to ModeTabUi(null),
                ),
                selected = TravelMode.COCHE,
                onSelected = {},
                transitTab = ModeTabUi("1 h 27 min"),
                transitSelected = true,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            TransitOptionRow(option = previewOptionUrbana, nowMs = 0L, onClick = {}, highlighted = true)
            TransitOptionRow(option = previewOptionLarga, nowMs = 0L, onClick = {})
            TransitOptionRow(option = previewOptionUrbana.copy(id = "c", cancelled = true), nowMs = 0L, onClick = {})
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/transit_list.png")
    }

    @Test
    fun transitTimeline() {
        setContent { TransitTimeline(rows = previewTimeline, modifier = Modifier.padding(end = 12.dp)) }
        composeRule.onAllNodesWithText("VER PARADAS")[0].performClick()
        composeRule.onRoot().captureRoboImage("src/test/screenshots/transit_timeline.png")
    }
}
