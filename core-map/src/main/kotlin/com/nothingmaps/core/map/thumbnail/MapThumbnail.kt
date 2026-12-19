package com.nothingmaps.core.map.thumbnail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.ui.theme.NColors

/**
 * Minimapa de una tarjeta de Guardados (D-48, maqueta 10: 112×112 dp): la foto de [MapThumbnailProvider] (z16, con el
 * punto de destino de miniatura). Mientras llega, o si no se puede hacer (sin red y sin caché), el sustituto: recuadro
 * `g14` con el mismo punto (disco `negro` r 7 dp + `rojo` r 4,6 dp, §7.3). Las esquinas las recorta quien lo usa
 * (`Modifier.clip`).
 */
@Composable
fun MapThumbnail(point: LatLng, modifier: Modifier, provider: MapThumbnailProvider) {
    BoxWithConstraints(modifier) {
        val sizePx = with(LocalDensity.current) { minOf(maxWidth, maxHeight).roundToPx() }
        val bitmap by produceState<ImageBitmap?>(initialValue = null, point, sizePx) {
            value = provider.thumbnail(point, sizePx)
        }
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Canvas(Modifier.fillMaxSize().background(NColors.g14)) {
                drawCircle(NColors.negro, radius = 7.dp.toPx())
                drawCircle(NColors.rojo, radius = 4.6.dp.toPx())
            }
        }
    }
}
