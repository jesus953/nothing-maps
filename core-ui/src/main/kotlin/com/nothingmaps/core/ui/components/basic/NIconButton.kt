package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Botón de icono circular (brief §7.4): 42 dp, fondo `g11`, icono 20–21 dp `g95`. En navegación
 * es 44 dp con fondo `g20` (pasa `size = 44.dp, background = NColors.g20`).
 */
@Composable
fun NIconButton(
    icon: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 42.dp,
    iconSize: androidx.compose.ui.unit.Dp = 20.dp,
    background: androidx.compose.ui.graphics.Color = NColors.g11,
    tint: androidx.compose.ui.graphics.Color = NColors.g95,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Preview(name = "NIconButton — 42dp", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NIconButtonPreview() {
    NothingTheme { NIconButton(icon = NIcons.compartir, contentDescription = "Compartir", onClick = {}) }
}

@Preview(name = "NIconButton — 44dp navegación", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NIconButtonNavPreview() {
    NothingTheme {
        NIconButton(
            icon = NIcons.brujula,
            contentDescription = "Brújula",
            onClick = {},
            size = 44.dp,
            background = NColors.g20,
        )
    }
}
