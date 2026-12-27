package com.nothingmaps.core.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Hoja de los 8 iconos de maniobra en matriz de puntos (T9.4, D-35): lo que `CarIcons` envía como
 * `CarIcon` para Android Auto, a 128 px (criterio de plan-auto.md §T9.4), sobre el fondo `negro`
 * de la tarjeta de maniobra del coche (D-33). A `160dpi` (mdpi, densidad 1×) para que 128 px de
 * bitmap salgan como 128 px reales en el PNG. Va a `docs/capturas/auto/` (no a
 * `src/test/screenshots/`, que es para las capturas del móvil, D-14) porque es del coche.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w1100dp-h180dp-160dpi", sdk = [34])
class DotMatrixBitmapsSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** Orden de los 8 tipos tal como los enumera el brief §7.6. */
    private val order = listOf(
        ManeuverKind.RECTO,
        ManeuverKind.DERECHA,
        ManeuverKind.IZQUIERDA,
        ManeuverKind.LEVE_DERECHA,
        ManeuverKind.LEVE_IZQUIERDA,
        ManeuverKind.CAMBIO_SENTIDO,
        ManeuverKind.ROTONDA,
        ManeuverKind.LLEGADA,
    )

    @Test
    fun `hoja de los 8 iconos de maniobra a 128px`() {
        composeRule.setContent {
            NothingTheme {
                Row(
                    modifier = Modifier
                        .background(NColors.negro)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (kind in order) {
                        val bitmap = remember(kind) { DotMatrixBitmaps.render(kind, sizePx = 128) }
                        Image(bitmap = bitmap.asImageBitmap(), contentDescription = null)
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("../docs/capturas/auto/t9.4-iconos.png")
    }
}
