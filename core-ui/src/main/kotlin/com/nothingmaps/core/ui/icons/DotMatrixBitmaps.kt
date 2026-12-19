package com.nothingmaps.core.ui.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.theme.NColors

/**
 * Iconos de maniobra en matriz de puntos, rasterizados a [Bitmap] (brief §7.6, D-35), para
 * `CarIcon` en Android Auto (T9.4): `CarIcon`/`IconCompat` no admiten Compose, así que esto es la
 * versión en bitmap de [com.nothingmaps.core.ui.components.viz.DotMatrixManeuver] con el mismo
 * aspecto Glyph — mismos patrones ([DotPatterns]), mismas proporciones y mismos dos colores de la
 * paleta cerrada (§3): punto encendido, radio `celda×0.41`, `g95`; punto apagado (siempre se
 * pinta, incluso donde no hay encendido, para dar el aspecto Glyph), radio `celda×0.185`, `g25`.
 *
 * Sin antialiasing a propósito: al ser un icono pequeño para una tarjeta de coche, un borde nítido
 * evita que el suavizado mezcle los dos colores en píxeles intermedios que ya no serían ninguno
 * de los de §3 (lo que comprueba `DotMatrixBitmapsTest`).
 */
object DotMatrixBitmaps {
    private const val GRID = 9
    private const val ON_RADIUS_RATIO = 0.41f
    private const val OFF_RADIUS_RATIO = 0.185f

    private val onPaint = Paint().apply {
        isAntiAlias = false
        style = Paint.Style.FILL
        color = NColors.g95.toArgb()
    }

    private val offPaint = Paint().apply {
        isAntiAlias = false
        style = Paint.Style.FILL
        color = NColors.g25.toArgb()
    }

    /**
     * Bitmap cuadrado de [sizePx] × [sizePx] (ARGB, fondo transparente fuera de los puntos) con
     * el patrón 9×9 de [kind].
     */
    fun render(kind: ManeuverKind, sizePx: Int): Bitmap {
        require(sizePx > 0) { "sizePx debe ser positivo: $sizePx" }
        val pattern = DotPatterns.of(kind)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cell = sizePx.toFloat() / GRID
        val onRadius = cell * ON_RADIUS_RATIO
        val offRadius = cell * OFF_RADIUS_RATIO
        for (row in 0 until GRID) {
            for (col in 0 until GRID) {
                val cx = (col + 0.5f) * cell
                val cy = (row + 0.5f) * cell
                canvas.drawCircle(cx, cy, offRadius, offPaint)
                if (pattern[row][col]) {
                    canvas.drawCircle(cx, cy, onRadius, onPaint)
                }
            }
        }
        return bitmap
    }
}
