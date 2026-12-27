package com.nothingmaps.feature.settings.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura de Ajustes (brief §9.9, calcada de `maquetas/11_ajustes.png`) a 412 dp de ancho (D-14),
 * mismos dos estados que sus `@Preview` en `SettingsScreen.kt`: fuentes de fábrica, y una fuente
 * propia (Texto) + un rol con el aviso amarillo de fichero inválido (Datos). NOTA: no se ha
 * ejecutado en este encargo (sin Gradle, cerrojo del integrador): hace falta
 * `recordRoborazziDebug` la primera vez para grabar el PNG base en `src/test/screenshots/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h1400dp-420dpi", sdk = [34])
class SettingsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(fileName: String, state: SettingsUiState) {
        composeRule.setContent {
            NothingTheme {
                SettingsScreen(state = state, onEvent = {}, onBack = {})
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    @Test
    fun fuentesDeFabrica() = capture(
        "settings_fabrica.png",
        SettingsUiState(
            openPlaceSheet = true,
            fonts = FontRole.entries.associateWith { FontRowUi(role = it) },
            loading = false,
        ),
    )

    @Test
    fun fuentePropiaYAviso() = capture(
        "settings_fuente_propia_y_aviso.png",
        SettingsUiState(
            openPlaceSheet = false,
            fonts = mapOf(
                FontRole.UI to FontRowUi(role = FontRole.UI, isCustom = true, fileName = "MiTipografia.ttf"),
                FontRole.MONO to FontRowUi(role = FontRole.MONO, error = true),
                FontRole.DOT to FontRowUi(role = FontRole.DOT),
            ),
            loading = false,
        ),
    )
}
