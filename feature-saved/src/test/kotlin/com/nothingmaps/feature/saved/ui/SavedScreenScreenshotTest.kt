package com.nothingmaps.feature.saved.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.domain.saved.SavedTab
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.model.SavedRouteRowUi
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura de `SavedScreen` (G.10, brief §9.8) a 412×920 dp (D-14) con los datos de `maquetas/10_guardados.png`
 * (Casa, Café Plaza, Playa del Faro, Mirador; 3 rutas guardadas): comparar a mano contra el PNG de la maqueta
 * (mismas posiciones ±2 dp, mismos colores, criterio de aceptación de G.10). Sin [MapThumbnailProvider] (null):
 * las miniaturas caen al sustituto `g14` con el punto — nada de MapLibre/nativo bajo Robolectric.
 *
 * NOTA: fichero sin ejecutar en este encargo (sin Gradle, cerrojo del integrador): hace falta
 * `recordRoborazziDebug` la primera vez para grabar el PNG base en `src/test/screenshots/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h920dp-420dpi", sdk = [34])
class SavedScreenScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(fileName: String, state: SavedUiState) {
        composeRule.setContent {
            NothingTheme { SavedScreen(state = state, onEvent = {}) }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    @Test
    fun favoritos() = capture("saved_screen_favoritos.png", sampleSavedUiState())

    @Test
    fun marcadoresVacio() = capture(
        "saved_screen_marcadores_vacio.png",
        sampleSavedUiState().copy(selected = SavedTab.Marcadores, home = null, work = null, places = emptyList(), markers = emptyList()),
    )

    @Test
    fun rutas() = capture(
        "saved_screen_rutas.png",
        sampleSavedUiState().copy(
            selected = SavedTab.Rutas,
            home = null,
            work = null,
            places = emptyList(),
            history = listOf(
                SavedRouteRowUi(tripId = "t1", mode = TravelMode.BICI, title = "Vuelta al río", statsLabel = "6,4 km · 28 min · +40 m"),
                SavedRouteRowUi(tripId = "t2", mode = TravelMode.PIE, title = "Paseo del faro", statsLabel = "3,1 km · 42 min"),
                SavedRouteRowUi(tripId = "t3", mode = TravelMode.COCHE, title = "Casa – trabajo", statsLabel = "4,2 km · 9 min"),
            ),
        ),
    )
}
