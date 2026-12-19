package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Criterio de aceptación de G.5 (`docs/plan-guardados.md` §6): la hoja de pulsación larga lleva
 * **los dos botones visibles a la vez** («Poner marcador» y «Cómo llegar»), sin depender de scroll,
 * a los 412 dp de ancho de las maquetas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LongPressSheetContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `los dos botones se ven a la vez a 412dp`() {
        composeRule.setContent {
            NothingTheme {
                LongPressSheetContent(
                    address = "Calle Las Tiendas, 12",
                    distanceLabel = "180 m",
                    onDirections = {},
                    onPutMarker = {},
                    modifier = Modifier.width(412.dp),
                )
            }
        }
        composeRule.onNodeWithText("Cómo llegar").assertIsDisplayed()
        composeRule.onNodeWithText("Poner marcador").assertIsDisplayed()
    }

    @Test
    fun `sin dirección se muestran las coordenadas`() {
        composeRule.setContent {
            NothingTheme {
                LongPressSheetContent(
                    address = "37,15240, −1,89450",
                    onDirections = {},
                    onPutMarker = {},
                    modifier = Modifier.width(412.dp),
                )
            }
        }
        composeRule.onNodeWithText("Cómo llegar").assertIsDisplayed()
        composeRule.onNodeWithText("Poner marcador").assertIsDisplayed()
        composeRule.onNodeWithText("37,15240, −1,89450".uppercase()).assertIsDisplayed()
    }
}
