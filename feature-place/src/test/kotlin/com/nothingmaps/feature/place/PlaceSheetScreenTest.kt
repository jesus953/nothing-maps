package com.nothingmaps.feature.place

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.core.ui.theme.NothingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura de la ficha de lugar colapsada (brief §9.3 recortado a la cabecera, D-14) a 412 dp de ancho: sin guardar
 * y guardada con la píldora «Guardado en Favoritos · CAMBIAR» (plan §4), sobre `PlaceSheetHeader` (G.5, sin tocar).
 * NOTA: no se ha ejecutado en este encargo (sin Gradle, cerrojo del integrador): hace falta `recordRoborazziDebug`
 * la primera vez para grabar el PNG base en `src/test/screenshots/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h500dp-420dpi", sdk = [34])
class PlaceSheetScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(fileName: String, state: PlaceSheetUiState) {
        composeRule.setContent {
            NothingTheme {
                PlaceSheet(state = state, onEvent = {})
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    @Test
    fun sinGuardar() = capture(
        "place_sheet_sin_guardar.png",
        PlaceSheetUiState(
            title = "Castillo del Cerro",
            subtitle = "Monumento · Cerro Alto",
            distance = "1,2 km",
            isSaved = false,
            canSave = true,
            loading = false,
        ),
    )

    @Test
    fun guardadoConToast() = capture(
        "place_sheet_guardado_con_toast.png",
        PlaceSheetUiState(
            title = "Café Plaza",
            subtitle = "Café · Olmar",
            distance = "350 m",
            isSaved = true,
            canSave = true,
            loading = false,
            toast = PlaceToastUi(UndoUi("Guardado en Favoritos", "CAMBIAR"), PlaceToastAction.CAMBIAR),
        ),
    )
}
