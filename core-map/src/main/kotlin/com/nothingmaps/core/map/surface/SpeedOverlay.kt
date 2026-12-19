package com.nothingmaps.core.map.surface

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors

/** Lo que enseña el velocímetro del coche: velocidad y límite (km/h). Sin velocidad no se pinta nada (como el móvil). */
internal data class SpeedReadout(val speedKmh: Int, val limitKmh: Int?) {
    /** Por encima del límite: el borde del velocímetro pasa a rojo (boceto F10-C, `Speedometer` del móvil). */
    val overLimit: Boolean get() = limitKmh != null && speedKmh > limitKmh
}

/**
 * Píldora con barra arriba del área estable del coche, con el estilo de la `RadarPill` del móvil (fondo `negro`, borde
 * `g28` o `rojo`, icono y texto `mono` en mayúsculas) y una barra debajo:
 * - aviso de radar propio (en vez de la alerta del sistema de Android Auto, petición del cliente 8-oct): [progress]
 *   fijo, que se llena al acercarse;
 * - cuenta atrás de «Ir directo» en la vista previa: [countdownStartMs] (`SystemClock.uptimeMillis`) y
 *   [countdownMs]; la barra avanza sola y `{s}` en [text] se cambia por los segundos que quedan.
 */
data class SurfaceBanner(
    val text: String,
    val iconRes: Int? = null,
    val iconArgb: Int? = null,
    val alert: Boolean = false,
    val progress: Float? = null,
    val countdownStartMs: Long? = null,
    val countdownMs: Long = 0,
)

/** Discos del velocímetro y de la señal de límite en píxeles de la superficie (centro, radio y grosor del borde). */
internal data class SpeedBadgeLayout(
    val speedCx: Float,
    val speedCy: Float,
    val speedRadius: Float,
    val speedBorder: Float,
    val limitCx: Float,
    val limitCy: Float,
    val limitRadius: Float,
    val limitRing: Float,
)

/**
 * Medidas del velocímetro y la señal de límite del coche (boceto F10-C, pintados en NUESTRA superficie). Son las del
 * `Speedometer` y la `SpeedLimitSign` del móvil (64 dp + 42 dp, 8 dp entre ellos, la señal centrada en alto) ×1,2,
 * porque se leen a la distancia del salpicadero; con eso quedan en la proporción del boceto (52/36 px al 50 %). Van
 * abajo a la izquierda del área ESTABLE, que el host no tapa ni con las tiras ni con la tarjeta de maniobra.
 * Pura (dp → px con [density] = dpi/160).
 */
internal object SpeedBadgeGeometry {
    const val SPEED_DP = 76f
    const val SPEED_BORDER_DP = 2.5f
    const val LIMIT_DP = 52f
    const val LIMIT_RING_DP = LIMIT_DP / 10.5f // el mismo grosor relativo que la señal del móvil
    const val GAP_DP = 10f
    const val MARGIN_DP = 16f
    const val SPEED_TEXT_DP = 26f
    const val UNIT_TEXT_DP = 10.5f
    const val LIMIT_TEXT_DP = LIMIT_DP * 0.4f

    /** [areaLeft]/[areaBottom]: borde izquierdo e inferior del área estable (px de la superficie). */
    fun layout(areaLeft: Int, areaBottom: Int, density: Float): SpeedBadgeLayout {
        val speedRadius = SPEED_DP * density / 2f
        val limitRadius = LIMIT_DP * density / 2f
        val margin = MARGIN_DP * density
        val speedCx = areaLeft + margin + speedRadius
        val cy = areaBottom - margin - speedRadius
        return SpeedBadgeLayout(
            speedCx = speedCx,
            speedCy = cy,
            speedRadius = speedRadius,
            speedBorder = SPEED_BORDER_DP * density,
            limitCx = speedCx + speedRadius + GAP_DP * density + limitRadius,
            limitCy = cy,
            limitRadius = limitRadius,
            limitRing = LIMIT_RING_DP * density,
        )
    }
}

/**
 * Capa por encima del `MapView` en la `Presentation` del coche: velocímetro (disco `negro`, borde `g28` o `rojo` si
 * excede, número Space Grotesk 600 `g95` y «KM/H» Space Mono `g57`) y señal de límite (disco `blanco` con aro `rojo` y
 * número `negro`), como en el móvil. Solo colores de `NColors`. Se repinta solo cuando cambia algo (≈1 Hz).
 */
@SuppressLint("ViewConstructor")
internal class SpeedOverlayView(context: Context, private val density: Float) : View(context) {

    private var readout: SpeedReadout? = null
    private var banner: SurfaceBanner? = null
    private var areaLeft = 0
    private var areaTop = 0
    private var areaRight = -1 // -1 = el de la vista
    private var areaBottom = -1 // -1 = el de la vista
    private var bannerLeft: Int? = null // borde izquierdo del hueco de la píldora (a la derecha de la tarjeta propia)
    private var panelRight: Int? = null
    private var panelBottom: Int? = null

    private val grotesk: Typeface = font(R.font.space_grotesk_600, Typeface.DEFAULT_BOLD)
    private val mono: Typeface = font(R.font.space_mono_400, Typeface.MONOSPACE)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val speedText = text(grotesk, SpeedBadgeGeometry.SPEED_TEXT_DP, NColors.g95.toArgb())
    private val unitText = text(mono, SpeedBadgeGeometry.UNIT_TEXT_DP, NColors.g57.toArgb()).apply { letterSpacing = 0.1f }
    private val limitText = text(grotesk, SpeedBadgeGeometry.LIMIT_TEXT_DP, NColors.negro.toArgb())
    private val unit = context.getString(R.string.unit_kmh).uppercase()
    private val bannerText = text(mono, BANNER_TEXT_DP, NColors.g95.toArgb()).apply {
        textAlign = Paint.Align.LEFT
        letterSpacing = 0.04f
    }
    private val rect = android.graphics.RectF()

    init {
        setWillNotDraw(false)
    }

    fun show(readout: SpeedReadout?) {
        if (readout == this.readout) return
        this.readout = readout
        invalidate()
    }

    fun showBanner(banner: SurfaceBanner?) {
        if (banner == this.banner) return
        this.banner = banner
        invalidate()
    }

    /**
     * Bordes del área estable; null = toda la vista. [bannerLeftPx]: con una tarjeta propia a la izquierda, la píldora
     * se centra a su derecha; el velocímetro sigue abajo del todo a la izquierda, debajo de la tarjeta (cliente, 8-oct).
     */
    fun setArea(left: Int?, bottom: Int?, top: Int? = null, right: Int? = null, bannerLeftPx: Int? = null) {
        val l = left ?: 0
        val b = bottom ?: -1
        val t = top ?: 0
        val r = right ?: -1
        if (l == areaLeft && b == areaBottom && t == areaTop && r == areaRight && bannerLeftPx == bannerLeft) return
        areaLeft = l
        areaBottom = b
        areaTop = t
        areaRight = r
        bannerLeft = bannerLeftPx
        invalidate()
    }

    /** Tarjeta propia (px): si el velocímetro no cabe debajo de ella, se pone a su derecha. */
    fun setPanel(right: Int?, bottom: Int?) {
        if (right == panelRight && bottom == panelBottom) return
        panelRight = right
        panelBottom = bottom
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        banner?.let { drawBanner(canvas, it) }
        val value = readout ?: return
        val bottom = if (areaBottom >= 0) areaBottom else height
        var l = SpeedBadgeGeometry.layout(areaLeft, bottom, density)
        val pr = panelRight
        val pb = panelBottom
        if (pr != null && pb != null && l.speedCy - l.speedRadius < pb + SpeedBadgeGeometry.GAP_DP * density) {
            l = SpeedBadgeGeometry.layout(pr - (SpeedBadgeGeometry.MARGIN_DP * density).toInt() + (SpeedBadgeGeometry.GAP_DP * density).toInt(), bottom, density)
        }

        fill.color = NColors.negro.toArgb()
        canvas.drawCircle(l.speedCx, l.speedCy, l.speedRadius, fill)
        stroke.color = (if (value.overLimit) NColors.rojo else NColors.g28).toArgb()
        stroke.strokeWidth = l.speedBorder
        canvas.drawCircle(l.speedCx, l.speedCy, l.speedRadius - l.speedBorder / 2f, stroke) // borde por dentro
        val number = speedText.fontMetrics
        val units = unitText.fontMetrics
        val numberH = number.descent - number.ascent
        val top = l.speedCy - (numberH + units.descent - units.ascent) / 2f
        canvas.drawText(value.speedKmh.toString(), l.speedCx, top - number.ascent, speedText)
        canvas.drawText(unit, l.speedCx, top + numberH - units.ascent, unitText)

        val limit = value.limitKmh ?: return
        fill.color = NColors.blanco.toArgb()
        canvas.drawCircle(l.limitCx, l.limitCy, l.limitRadius, fill)
        stroke.color = NColors.rojo.toArgb()
        stroke.strokeWidth = l.limitRing
        canvas.drawCircle(l.limitCx, l.limitCy, l.limitRadius - l.limitRing / 2f, stroke)
        val m = limitText.fontMetrics
        canvas.drawText(limit.toString(), l.limitCx, l.limitCy - (m.ascent + m.descent) / 2f, limitText)
    }

    private fun drawBanner(canvas: Canvas, b: SurfaceBanner) {
        val right = if (areaRight >= 0) areaRight else width
        val start = b.countdownStartMs
        val progress: Float?
        val label: String
        if (start != null && b.countdownMs > 0) {
            val elapsed = (android.os.SystemClock.uptimeMillis() - start).coerceAtLeast(0)
            progress = (elapsed.toFloat() / b.countdownMs).coerceIn(0f, 1f)
            val secondsLeft = ((b.countdownMs - elapsed + 999) / 1000).coerceAtLeast(0)
            label = b.text.replace("{s}", secondsLeft.toString()).uppercase()
            if (progress < 1f) postInvalidateOnAnimation()
        } else {
            progress = b.progress?.coerceIn(0f, 1f)
            label = b.text.uppercase()
        }
        val h = BANNER_H_DP * density
        val padH = BANNER_PAD_DP * density
        val iconSize = BANNER_ICON_DP * density
        val gap = BANNER_GAP_DP * density
        val icon = b.iconRes?.let { runCatching { ContextCompat.getDrawable(context, it) }.getOrNull()?.mutate() }
        val w = padH * 2 + bannerText.measureText(label) + if (icon != null) iconSize + gap else 0f
        // Centrada en el hueco a la derecha de la tarjeta; si no cabe, pegada al borde derecho del área.
        val cx = (((bannerLeft ?: areaLeft).coerceAtLeast(areaLeft) + right) / 2f)
            .coerceAtMost(right - w / 2f - BANNER_MARGIN_DP * density)
            .coerceAtLeast(areaLeft + w / 2f)
        val top = areaTop + BANNER_MARGIN_DP * density
        rect.set(cx - w / 2f, top, cx + w / 2f, top + h)
        fill.color = NColors.negro.toArgb()
        canvas.drawRoundRect(rect, h / 2f, h / 2f, fill)
        stroke.color = (if (b.alert) NColors.rojo else NColors.g28).toArgb()
        stroke.strokeWidth = density
        rect.inset(density / 2f, density / 2f)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, stroke)
        var x = cx - w / 2f + padH
        if (icon != null) {
            val iy = top + (h - iconSize) / 2f
            icon.setBounds(x.toInt(), iy.toInt(), (x + iconSize).toInt(), (iy + iconSize).toInt())
            b.iconArgb?.let { icon.setTint(it) }
            icon.draw(canvas)
            x += iconSize + gap
        }
        val m = bannerText.fontMetrics
        canvas.drawText(label, x, top + h / 2f - (m.ascent + m.descent) / 2f, bannerText)
        if (progress != null) {
            // Barra bajo la píldora, de su mismo ancho (sin las puntas redondas): pista g28 y relleno en el acento.
            val barH = BANNER_BAR_DP * density
            val barTop = top + h + BANNER_BAR_GAP_DP * density
            val l = cx - w / 2f + h / 2f
            val r = cx + w / 2f - h / 2f
            rect.set(l, barTop, r, barTop + barH)
            fill.color = NColors.g28.toArgb()
            canvas.drawRoundRect(rect, barH / 2f, barH / 2f, fill)
            if (progress > 0f) {
                rect.set(l, barTop, l + (r - l) * progress, barTop + barH)
                fill.color = NColors.rojo.toArgb()
                canvas.drawRoundRect(rect, barH / 2f, barH / 2f, fill)
            }
        }
    }

    private companion object {
        // La RadarPill del móvil (36 dp, mono 13, icono 17) ×1,08: algo mayor para leerla desde el asiento (×1,2 era
        // demasiado en pantalla completa, cliente 8-oct).
        const val BANNER_H_DP = 39f
        const val BANNER_TEXT_DP = 14f
        const val BANNER_ICON_DP = 18f
        const val BANNER_PAD_DP = 15f
        const val BANNER_GAP_DP = 9f
        const val BANNER_MARGIN_DP = 12f
        const val BANNER_BAR_DP = 4.5f
        const val BANNER_BAR_GAP_DP = 6f
    }

    private fun text(face: Typeface, sizeDp: Float, argb: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face
        textSize = sizeDp * density
        color = argb
        textAlign = Paint.Align.CENTER
    }

    private fun font(resId: Int, fallback: Typeface): Typeface =
        runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: fallback
}
