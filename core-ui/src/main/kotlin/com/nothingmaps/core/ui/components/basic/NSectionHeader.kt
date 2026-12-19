package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Cabecera de sección (brief §4, «ACCESOS RÁPIDOS», «RECIENTES»): Space Mono 11sp MAYÚSC.
 * `+0.10em`, color `g57`. Mayúsculas con `.uppercase()`, nunca en el string. Acción opcional a la
 * derecha («EDITAR» en la maqueta 01), en el mismo estilo pero sin atenuar.
 */
@Composable
fun NSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title.uppercase(), style = NTheme.typography.section, color = NColors.g57)
        if (action != null) {
            val interactionSource = remember { MutableInteractionSource() }
            Text(
                text = action.uppercase(),
                style = NTheme.typography.section,
                color = NColors.g95,
                modifier = if (onActionClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onActionClick,
                    )
                } else {
                    Modifier
                },
            )
        }
    }
}

@Preview(name = "NSectionHeader — solo título", widthDp = 380, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSectionHeaderPreview() {
    NothingTheme { NSectionHeader(title = "Accesos rápidos") }
}

@Preview(name = "NSectionHeader — con acción", widthDp = 380, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSectionHeaderActionPreview() {
    NothingTheme { NSectionHeader(title = "Accesos rápidos", action = "Editar", onActionClick = {}) }
}
