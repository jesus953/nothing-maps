package com.nothingmaps.core.map.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors

/**
 * Icono de radar del mapa (boceto F10-A): disco `g20` de 30 dp con aro `amarillo` de 2 dp y el icono `radar` en `g95`
 * de 18 dp. Se dibuja una vez por estilo con el `pixelRatio` del mapa.
 */
internal object RadarPinBitmap {
    const val IMAGE_ID = "radar-pin"

    fun render(context: Context, pixelRatio: Float): Bitmap {
        val dp = pixelRatio
        val size = (30 * dp).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = size / 2f
        val ring = 2 * dp
        c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NColors.amarillo.toArgb() })
        c.drawCircle(r, r, r - ring, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NColors.g20.toArgb() })
        val icon = (18 * dp).toInt()
        ContextCompat.getDrawable(context, NIcons.radar)?.mutate()?.apply {
            setTint(NColors.g95.toArgb())
            val o = ((size - icon) / 2f).toInt()
            setBounds(o, o, o + icon, o + icon)
            draw(c)
        }
        return bmp
    }
}
