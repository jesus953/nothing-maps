package com.nothingmaps.core.map.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.DisplayMetrics
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.theme.NColors
import kotlin.math.roundToInt

/**
 * Bitmap de la burbuja de tiempo (brief §5): fondo rojo y texto blanco 13sp/600 en la ruta principal;
 * `g11` con borde `g36` y texto `g79` en la alternativa, esquina 9 dp, icono del modo a la izquierda.
 * Se registra en el estilo con `Style.addImage(RouteFeatures.bubbleImageId(route.id), bitmap)`.
 *
 * Android puro (usa `Canvas`): la parte pura y testeable en JVM (corte de geometria, posicion de la
 * burbuja) vive en `overlay/RouteFeatures.kt`.
 */
object RouteBubbleBitmaps {
    private const val CORNER_DP = 9f
    private const val TEXT_SIZE_SP = 13f
    private const val PAD_H_DP = 10f
    private const val PAD_V_DP = 6f
    private const val ICON_DP = 14f
    private const val ICON_GAP_DP = 4f
    private const val BORDER_DP = 1f

    /** Dibuja la burbuja de [route] con el texto [text] (p.ej. «3 min») a la densidad de pantalla [density]. */
    fun render(context: Context, route: RouteDisplay, text: String, density: Float): Bitmap {
        fun px(dp: Float) = dp * density
        val main = route.role == RouteRole.PRINCIPAL
        val bg = if (main) NColors.rojo else NColors.g11
        val textColor = if (main) NColors.blanco else NColors.g79

        val typeface = ResourcesCompat.getFont(context, com.nothingmaps.core.ui.R.font.space_grotesk_600)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor.toArgb()
            textSize = px(TEXT_SIZE_SP)
            this.typeface = typeface
        }
        val textWidth = textPaint.measureText(text)
        val iconPx = px(ICON_DP)
        val iconGapPx = px(ICON_GAP_DP)
        val padH = px(PAD_H_DP)
        val padV = px(PAD_V_DP)
        val height = iconPx.coerceAtLeast(textPaint.textSize) + padV * 2
        val width = padH * 2 + iconPx + iconGapPx + textWidth

        val bitmap = Bitmap.createBitmap(
            width.roundToInt().coerceAtLeast(1),
            height.roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        // MapLibre toma el pixelRatio de la imagen de `bitmap.density / 160`: sin esto usaría la densidad de la
        // pantalla (2,625) y la burbuja, dibujada a [density] (3), saldría un 14 % mayor que el resto del mapa.
        bitmap.density = (density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
        val canvas = Canvas(bitmap)
        val cornerPx = px(CORNER_DP)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg.toArgb() }
        canvas.drawRoundRect(RectF(0f, 0f, width, height), cornerPx, cornerPx, bgPaint)
        if (!main) {
            val strokePx = px(BORDER_DP)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = NColors.g36.toArgb()
                style = Paint.Style.STROKE
                strokeWidth = strokePx
            }
            val inset = strokePx / 2f
            canvas.drawRoundRect(
                RectF(inset, inset, width - inset, height - inset),
                cornerPx,
                cornerPx,
                borderPaint,
            )
        }
        val iconRes = when (route.mode) {
            TravelMode.COCHE -> com.nothingmaps.core.ui.R.drawable.ic_ui_coche
            TravelMode.PIE -> com.nothingmaps.core.ui.R.drawable.ic_ui_pie
            TravelMode.BICI -> com.nothingmaps.core.ui.R.drawable.ic_ui_bici
        }
        ContextCompat.getDrawable(context, iconRes)?.mutate()?.apply {
            setTint(textColor.toArgb())
            val top = ((height - iconPx) / 2f).roundToInt()
            setBounds(padH.roundToInt(), top, (padH + iconPx).roundToInt(), top + iconPx.roundToInt())
            draw(canvas)
        }
        val fm = textPaint.fontMetrics
        val textY = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, padH + iconPx + iconGapPx, textY, textPaint)
        return bitmap
    }
}
