package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Píldora (brief §7.5): altura 36, radio 18, fondo `g11`, borde `g20`, texto 14sp. Seleccionada:
 * fondo `g95`, texto negro. Se usa en carrusel horizontal con gap 8 y padding lateral 16 (lo monta
 * quien la use, con `LazyRow`); `NPill` es solo la celda. `trailing` es el dato mono opcional
 * («7 MIN» de la maqueta 01), ya en mayúsculas al pasarlo.
 */
@Composable
fun NPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    selected: Boolean = false,
    trailing: String? = null,
) {
    val background = if (selected) NColors.g95 else NColors.g11
    val border = if (selected) NColors.g95 else NColors.g20
    val content = if (selected) NColors.negro else NColors.g95
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .height(36.dp)
            .wrapContentWidth()
            .clip(NShapes.pill)
            .background(background, NShapes.pill)
            .border(1.dp, border, NShapes.pill)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            style = NTheme.typography.body.copy(fontSize = 14.sp),
            color = content,
        )
        if (trailing != null) {
            Text(
                text = trailing.uppercase(),
                style = NTheme.typography.monoSmall,
                color = if (selected) NColors.negro else NColors.g57,
            )
        }
    }
}

@Preview(name = "NPill — normal", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NPillPreview() {
    NothingTheme { NPill(text = "Cafeterías", onClick = {}, icon = NIcons.mas) }
}

@Preview(name = "NPill — con trailing", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NPillTrailingPreview() {
    NothingTheme { NPill(text = "Casa", onClick = {}, icon = NIcons.casa, trailing = "7 min") }
}

@Preview(name = "NPill — seleccionada", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NPillSelectedPreview() {
    NothingTheme { NPill(text = "Coche", onClick = {}, selected = true) }
}
