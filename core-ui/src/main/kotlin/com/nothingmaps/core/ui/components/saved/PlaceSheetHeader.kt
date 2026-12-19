package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Cabecera de la ficha de lugar colapsada (D-46, embrión de §9.3 — la ficha completa con minimapa
 * es G.7/T8.x, fuera de este encargo): título + subtítulo («Restaurante · Madrid» o dirección) con
 * la distancia a la derecha, estrella (rellena y amarilla si está guardado, §3.2) y «Cómo llegar».
 * Va dentro de la hoja colapsada del slot `placeSheet` de Explorar (plan §2.5); no navega ni guarda
 * nada por sí sola.
 */
@Composable
fun PlaceSheetHeader(
    title: String,
    onDirections: () -> Unit,
    onStarClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    distance: String? = null,
    isSaved: Boolean = false,
    canSave: Boolean = true,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = NTheme.typography.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (distance != null) {
                Text(text = distance.uppercase(), style = NTheme.typography.monoSmall, color = NColors.g57)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NIconButton(
                icon = if (isSaved) NIcons.estrellaLlena else NIcons.estrella,
                contentDescription = stringResource(R.string.saved_added_to_favorites),
                onClick = onStarClick,
                tint = if (isSaved) NColors.amarillo else NColors.g95,
            )
            NButton(
                text = stringResource(R.string.saved_directions),
                onClick = onDirections,
                icon = NIcons.ruta,
                enabled = canSave,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(name = "PlaceSheetHeader — sin guardar", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun PlaceSheetHeaderPreview() {
    NothingTheme {
        PlaceSheetHeader(
            title = "Castillo del Cerro",
            subtitle = "Monumento · Cerro Alto",
            distance = "1,2 km",
            onDirections = {},
            onStarClick = {},
        )
    }
}

@Preview(name = "PlaceSheetHeader — guardado", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun PlaceSheetHeaderSavedPreview() {
    NothingTheme {
        PlaceSheetHeader(
            title = "Café Plaza",
            subtitle = "Plaza Mayor · Casco antiguo",
            isSaved = true,
            onDirections = {},
            onStarClick = {},
        )
    }
}
