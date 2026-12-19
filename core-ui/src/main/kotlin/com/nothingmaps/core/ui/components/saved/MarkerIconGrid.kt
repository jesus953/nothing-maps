package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.ui.icons.MarkerIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Rejilla de los 20 iconos de marcador (D-45, plan §4 «Poner marcador»): celdas 56 dp, icono 24 dp
 * `g79`; el seleccionado se invierte (§3.3): disco `g95`, icono `negro`. Orden = orden de
 * [MarkerIcon.entries] (5×4, D-45). Sin `LazyVerticalGrid`: son siempre 20 celdas fijas dentro de una
 * hoja que ya tiene su propio scroll.
 */
@Composable
fun MarkerIconGrid(
    selected: MarkerIcon,
    onSelect: (MarkerIcon) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 5,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MarkerIcon.entries.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { icon ->
                    MarkerIconCell(icon = icon, isSelected = icon == selected, onClick = { onSelect(icon) })
                }
                // Última fila incompleta (20 / 5 = 4 filas exactas hoy, pero si cambia el número de
                // iconos esto evita que SpaceBetween empuje la última celda al borde derecho.
                repeat(columns - row.size) {
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(56.dp))
                }
            }
        }
    }
}

@Composable
private fun MarkerIconCell(icon: MarkerIcon, isSelected: Boolean, onClick: () -> Unit) {
    val background = if (isSelected) NColors.g95 else NColors.negro
    val tint = if (isSelected) NColors.negro else NColors.g79
    val interactionSource = remember { MutableInteractionSource() }
    val label = stringResource(MarkerIcons.label(icon))
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(background, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(MarkerIcons.drawable(icon)),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Preview(name = "MarkerIconGrid — PUNTO seleccionado", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerIconGridPreview() {
    NothingTheme {
        MarkerIconGrid(selected = MarkerIcon.PUNTO, onSelect = {}, modifier = Modifier.padding(16.dp))
    }
}

@Preview(name = "MarkerIconGrid — CORAZON seleccionado", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerIconGridSelectedPreview() {
    NothingTheme {
        MarkerIconGrid(selected = MarkerIcon.CORAZON, onSelect = {}, modifier = Modifier.padding(16.dp))
    }
}
