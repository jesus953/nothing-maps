package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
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
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * FAB del mapa (brief §7.4): cuadrado redondeado (no círculo). Por defecto 48 dp, radio 16 dp,
 * fondo `g11`, borde 1 dp `g20`, icono 22 dp `g95` (`capas`, `ubicar`). El FAB de «rutas» es
 * rojo, 56 dp, radio 18, icono blanco 26 dp, sin borde: pasa `variant = NFabVariant.ROUTES`.
 */
enum class NFabVariant { MAP, ROUTES }

@Composable
fun NFab(
    icon: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: NFabVariant = NFabVariant.MAP,
) {
    val size = if (variant == NFabVariant.ROUTES) 56.dp else 48.dp
    val shape = if (variant == NFabVariant.ROUTES) NShapes.fabRoutes else NShapes.fab
    val background = if (variant == NFabVariant.ROUTES) NColors.rojo else NColors.g11
    val tint = if (variant == NFabVariant.ROUTES) NColors.blanco else NColors.g95
    val iconSize = if (variant == NFabVariant.ROUTES) 26.dp else 22.dp
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .nDropShadow(shape)
            .clip(shape)
            .background(background, shape)
            .then(
                if (variant == NFabVariant.MAP) {
                    Modifier.border(1.dp, NColors.g20, shape)
                } else {
                    Modifier
                },
            )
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

@Preview(name = "NFab — mapa", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NFabMapPreview() {
    NothingTheme { NFab(icon = NIcons.capas, contentDescription = "Capas", onClick = {}) }
}

@Preview(name = "NFab — rutas (rojo)", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NFabRoutesPreview() {
    NothingTheme {
        NFab(icon = NIcons.ruta, contentDescription = "Rutas", onClick = {}, variant = NFabVariant.ROUTES)
    }
}
