package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Píldora de aviso con acción (plan §4): «Marcador borrado · DESHACER» (5 s, sin diálogo) y
 * «Guardado en Favoritos · CAMBIAR» (4 s) son la misma forma con textos distintos — el tiempo de
 * autodescarte lo controla quien la muestra (`LaunchedEffect` + `delay`), no este componente.
 * Fondo `g11` (§3.1), texto `g95`, acción en rojo (§3.2: acción primaria).
 */
@Composable
fun UndoPill(undo: UndoUi, onActionClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .wrapContentWidth()
            .clip(NShapes.pill)
            .background(NColors.g11, NShapes.pill)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = undo.message, style = NTheme.typography.body, color = NColors.g95)
        Text(
            text = " · ${undo.actionLabel}",
            style = NTheme.typography.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
            color = NColors.rojo,
            modifier = Modifier.clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onActionClick,
            ),
        )
    }
}

@Preview(name = "UndoPill — marcador borrado", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun UndoPillDeletePreview() {
    NothingTheme {
        UndoPill(undo = UndoUi(message = "Marcador borrado", actionLabel = "DESHACER"), onActionClick = {})
    }
}

@Preview(name = "UndoPill — guardado en favoritos", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun UndoPillSavedPreview() {
    NothingTheme {
        UndoPill(undo = UndoUi(message = "Guardado en Favoritos", actionLabel = "CAMBIAR"), onActionClick = {})
    }
}
