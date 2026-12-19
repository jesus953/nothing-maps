package com.nothingmaps.core.ui.components.basic

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sombra plana de Nothing Maps (§3.3 «sombras: solo rgba(0,0,0,.55), difusas»; §7.2 hoja inferior
 * `0 -8dp 30dp`). No usa `Modifier.shadow` porque en M3 arrastra elevación tonal (aclara la
 * superficie) y no expone un radio de difuminado literal: aquí se dibuja con `BlurMaskFilter`
 * directamente, sin ningún tinte de superficie.
 */
fun Modifier.nDropShadow(
    shape: Shape,
    blur: Dp = 24.dp,
    offsetY: Dp = 6.dp,
    color: Color = Color.Black.copy(alpha = 0.55f),
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply {
        when (outline) {
            is Outline.Rounded -> addRoundRect(outline.roundRect)
            is Outline.Rectangle -> addRect(outline.rect)
            is Outline.Generic -> addPath(outline.path)
        }
    }.asAndroidPath()
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            isAntiAlias = true
            this.color = color.toArgb()
            if (blur.toPx() > 0f) {
                maskFilter = BlurMaskFilter(blur.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        }
        canvas.nativeCanvas.save()
        canvas.nativeCanvas.translate(0f, offsetY.toPx())
        canvas.nativeCanvas.drawPath(path, paint)
        canvas.nativeCanvas.restore()
    }
}
