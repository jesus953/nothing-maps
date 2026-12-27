package com.nothingmaps.feature.place

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.ui.theme.NothingTheme
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capturas de la ficha de una parada a 360 dp de ancho (el móvil más estrecho que se cuida): líneas por modo con
 * «+N», salidas con destinos largos (alemán, eslovaco), retraso y cancelada; cargando; y sin conexión.
 * Se graban con `recordRoborazziDebug` en `src/test/screenshots/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w360dp-h900dp-420dpi", sdk = [34])
class StopTransitScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val base = PlaceSheetUiState(
        title = "Rennweg",
        subtitle = "Tranvía · Wien",
        distance = "350 m",
        canSave = true,
        loading = false,
    )

    private fun capture(fileName: String, transit: StopTransitUi) {
        composeRule.setContent {
            NothingTheme { PlaceSheet(state = base.copy(transit = transit), onEvent = {}) }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    /** La tarjeta sola, entera (en la ficha la hoja se corta a 600 dp y el resto se ve deslizando). */
    @Test
    fun tarjetaEntera() {
        composeRule.setContent {
            NothingTheme {
                Box(modifier = Modifier.background(Color.Black).padding(vertical = 12.dp)) {
                    StopTransitCard(StopTransitPreviewData.lleno.copy(departuresExpanded = false), onEvent = {})
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/stop_transit_tarjeta_360.png")
    }

    @Test
    fun conLineasYSalidas() = capture("stop_transit_lleno_360.png", StopTransitPreviewData.lleno)

    @Test
    fun cargando() = capture("stop_transit_cargando_360.png", StopTransitUi(loading = true))

    @Test
    fun sinConexion() = capture(
        "stop_transit_sin_conexion_360.png",
        StopTransitUi(error = true, lineGroups = StopTransitPreviewData.lleno.lineGroups.take(1)),
    )
}
