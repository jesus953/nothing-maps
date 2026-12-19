package com.nothingmaps.core.ui.theme

import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

/**
 * Sombra de Nothing Maps (brief §3.3: «solo `rgba(0,0,0,.55)`, difusas (`0 6dp 24dp`). Sin
 * elevación Material por defecto»). `Modifier.shadow` por sí solo tiñe con el `primary` del
 * `colorScheme` (rojo aquí): esta variante fija siempre `ambientColor`/`spotColor` a negro al 55 %.
 */
fun Modifier.nShadow(elevation: Dp, shape: Shape = RectangleShape): Modifier = shadow(
    elevation = elevation,
    shape = shape,
    ambientColor = NColors.negro.copy(alpha = 0.55f),
    spotColor = NColors.negro.copy(alpha = 0.55f),
)
