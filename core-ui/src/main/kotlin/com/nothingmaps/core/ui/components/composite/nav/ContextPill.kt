package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Píldora contextual de navegación a pie/bici, abajo a la izquierda (brief §9.6): «Casco antiguo ·
 * empedrado», «Escaleras en 60 m», «Sendero»… El texto ya viene formado por quien la usa (a partir de
 * `NavigationState.contextHint`/`contextHintDistanceM` + `FormatUseCase`); [icon] es opcional porque el
 * brief no fija uno fijo por tipo de pista, solo el texto.
 */
@Composable
fun ContextPill(text: String, modifier: Modifier = Modifier, icon: Int? = null) {
    Row(
        modifier = modifier
            .height(36.dp)
            .wrapContentWidth()
            .clip(NShapes.pill)
            .background(NColors.g11, NShapes.pill)
            .border(1.dp, NColors.g20, NShapes.pill)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = NColors.g79,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(text = text, style = NTheme.typography.body.copy(fontSize = 14.sp), color = NColors.g79)
    }
}

@Preview(name = "ContextPill — solo texto", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ContextPillPreview() {
    NothingTheme { ContextPill(text = "Casco antiguo · empedrado") }
}

@Preview(name = "ContextPill — con icono", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ContextPillWithIconPreview() {
    NothingTheme { ContextPill(text = "Escaleras en 60 m", icon = com.nothingmaps.core.ui.icons.NIcons.escaleras) }
}
