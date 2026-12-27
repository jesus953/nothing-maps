package com.nothingmaps.core.ui.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Muestra tipográfica de T1.1 (brief §4): los tres estilos Doto («héroe») y la escala entera de
 * Space Grotesk / Space Mono, capturada a `w412dp-h920dp-420dpi` (D-14).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h920dp-420dpi", sdk = [34])
class TypeSampleScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `muestra tipografica completa`() {
        composeRule.setContent {
            NothingTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(NColors.negro)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DotoText("24", DotoRole.DISPLAY)
                    DotoText("130", DotoRole.BIG)
                    DotoText("10:27", DotoRole.MID)
                    Text("30 min", style = NTheme.typography.numBig, color = NColors.g95)
                    Text("22 resumen", style = NTheme.typography.num, color = NColors.g95)
                    Text("16 MONO NUM", style = NTheme.typography.monoNum, color = NColors.g95)
                    Text("Castillo del Cerro", style = NTheme.typography.title, color = NColors.g95)
                    Text("Subtítulo 17sp", style = NTheme.typography.subtitle, color = NColors.g95)
                    Text("Cuerpo 15sp normal", style = NTheme.typography.body, color = NColors.g95)
                    Text("Cuerpo secundario 13.5sp", style = NTheme.typography.body2)
                    Text("MONO 14 MAYÚSC.".uppercase(), style = NTheme.typography.mono, color = NColors.g95)
                    Text("mono-small 11.5".uppercase(), style = NTheme.typography.monoSmall, color = NColors.g79)
                    Text("Accesos rápidos".uppercase(), style = NTheme.typography.section)
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/type_sample.png")
    }
}
