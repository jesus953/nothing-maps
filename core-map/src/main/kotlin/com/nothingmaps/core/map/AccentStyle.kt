package com.nothingmaps.core.map

import android.graphics.Bitmap
import android.graphics.Color as AColor
import androidx.compose.ui.graphics.toArgb
import com.nothingmaps.core.ui.theme.NColors
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory

/**
 * Estilo «Essential» (Ajustes → Estilo, petición del cliente 8-oct): el rojo del estilo del mapa pasa al acento
 * vigente ([NColors.rojo]). Se aplica al cargar cada estilo: las capas de ruta con `#D71921` y las imágenes rojas del
 * sprite (puck, flecha de navegación, pin de destino), recoloreando los píxeles rojizos y conservando su alfa y sombreado.
 * Con el estilo Nothing no hace nada.
 */
internal object AccentStyle {
    private const val NOTHING_RED = 0xFFD71921.toInt()
    private val ROUTE_LAYERS = listOf("route-coche-main", "route-pie-main")
    private val RED_IMAGES = listOf("puck", "arrow-nav", "pin-dest", "dest-dot")

    fun apply(style: Style) {
        val accent = NColors.rojo.toArgb()
        if (accent == NOTHING_RED) return
        val hex = String.format("#%06X", accent and 0xFFFFFF)
        for (id in ROUTE_LAYERS) (style.getLayer(id) as? LineLayer)?.setProperties(PropertyFactory.lineColor(hex))
        for (id in RED_IMAGES) {
            val image = style.getImage(id) ?: continue
            style.addImage(id, recolor(image, accent))
        }
    }

    /** Los píxeles con tono rojo (dominante R, poca G y B) pasan al acento con la misma luminosidad relativa y alfa. */
    private fun recolor(src: Bitmap, accent: Int): Bitmap {
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val ar = AColor.red(accent)
        val ag = AColor.green(accent)
        val ab = AColor.blue(accent)
        for (i in px.indices) {
            val c = px[i]
            val a = AColor.alpha(c)
            if (a == 0) continue
            val r = AColor.red(c)
            val g = AColor.green(c)
            val b = AColor.blue(c)
            if (r > 90 && r > g * 2 && r > b * 2) {
                val k = r / 215f // el rojo Nothing tiene R=215: sombras más oscuras conservan su proporción
                px[i] = AColor.argb(a, (ar * k).toInt().coerceIn(0, 255), (ag * k).toInt().coerceIn(0, 255), (ab * k).toInt().coerceIn(0, 255))
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        return bmp
    }
}
