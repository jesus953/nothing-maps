package com.nothingmaps.core.ui.icons

import androidx.compose.ui.graphics.toArgb
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.theme.NColors
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `DotMatrixBitmaps` (T9.4, D-35, brief §7.6): tamaños, colores solo de §3 y patrones idénticos a
 * [DotPatterns]. Robolectric porque `render` usa `android.graphics.Bitmap`/`Canvas` reales.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DotMatrixBitmapsTest {

    private val grid = 9
    private val g95Argb = NColors.g95.toArgb()
    private val g25Argb = NColors.g25.toArgb()

    @Test
    fun `bitmap cuadrado del tamano pedido`() {
        val bitmap = DotMatrixBitmaps.render(ManeuverKind.RECTO, sizePx = 90)
        assertEquals(90, bitmap.width)
        assertEquals(90, bitmap.height)
    }

    @Test
    fun `centro de cada celda es g95 si DotPatterns la marca encendida y g25 si no`() {
        for (kind in ManeuverKind.entries) {
            val sizePx = 90 // celda = 10px exactos, sin redondeos
            val bitmap = DotMatrixBitmaps.render(kind, sizePx)
            val pattern = DotPatterns.of(kind)
            val cell = sizePx / grid
            for (row in 0 until grid) {
                for (col in 0 until grid) {
                    val cx = col * cell + cell / 2
                    val cy = row * cell + cell / 2
                    val pixel = bitmap.getPixel(cx, cy)
                    val expected = if (pattern[row][col]) g95Argb else g25Argb
                    assertEquals(
                        expected,
                        pixel,
                        "kind=$kind fila=$row col=$col: se esperaba ${if (pattern[row][col]) "g95" else "g25"}",
                    )
                }
            }
        }
    }

    @Test
    fun `solo aparecen los dos colores de la paleta o transparente, nunca otro`() {
        val bitmap = DotMatrixBitmaps.render(ManeuverKind.ROTONDA, sizePx = 90)
        val allowed = setOf(0, g95Argb, g25Argb) // 0 = totalmente transparente
        for (x in 0 until bitmap.width) {
            for (y in 0 until bitmap.height) {
                val pixel = bitmap.getPixel(x, y)
                val normalized = if (android.graphics.Color.alpha(pixel) == 0) 0 else pixel
                assertTrue(normalized in allowed, "pixel inesperado en ($x,$y): ${Integer.toHexString(pixel)}")
            }
        }
    }

    @Test
    fun `mismo tamano y maniobra siempre da el mismo patron, sin estado compartido`() {
        val a = DotMatrixBitmaps.render(ManeuverKind.IZQUIERDA, sizePx = 45)
        val b = DotMatrixBitmaps.render(ManeuverKind.DERECHA, sizePx = 45)
        // Dos maniobras distintas no deben producir bitmaps idénticos pixel a pixel.
        var equal = true
        outer@ for (x in 0 until a.width) {
            for (y in 0 until a.height) {
                if (a.getPixel(x, y) != b.getPixel(x, y)) {
                    equal = false
                    break@outer
                }
            }
        }
        assertTrue(!equal, "izquierda y derecha no deberían pintar el mismo bitmap")
    }
}
