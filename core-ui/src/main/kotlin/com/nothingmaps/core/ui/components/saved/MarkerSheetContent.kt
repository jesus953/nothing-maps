package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.icons.MarkerIcons
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Contenido de la hoja de un marcador propio ya puesto (brief §9.1, plan §4 «Tocar un marcador»):
 * disco 40 dp `g11` con su icono `g95`, nombre (o «Marcador») 17sp/500, dirección `g57`, y tres
 * botones: «Cómo llegar» primario, «Editar» y «Borrar» secundarios. §8 no tiene un icono de lápiz
 * ni de papelera, así que «Editar»/«Borrar» van solo con texto (el brief permite `NIconButton`
 * cuando no caben, pero no inventar un icono que no está en la hoja de iconos).
 */
@Composable
fun MarkerSheetContent(
    icon: MarkerIcon,
    name: String,
    address: String?,
    onDirections: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(NColors.g11, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(MarkerIcons.drawable(icon)),
                    contentDescription = null,
                    tint = NColors.g95,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    text = name,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (address != null) {
                    Text(
                        text = address,
                        style = NTheme.typography.body2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NButton(
                text = stringResource(R.string.saved_directions),
                onClick = onDirections,
                icon = NIcons.ruta,
                modifier = Modifier.weight(1.4f),
            )
            NButton(
                text = stringResource(R.string.saved_edit),
                onClick = onEdit,
                variant = NButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f),
            )
            NButton(
                text = stringResource(R.string.saved_delete),
                onClick = onDelete,
                variant = NButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(name = "MarkerSheetContent — con nombre y dirección", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerSheetContentPreview() {
    NothingTheme {
        MarkerSheetContent(
            icon = MarkerIcon.BARCO,
            name = "Casa de Juan",
            address = "Calle Murcia, 14",
            onDirections = {},
            onEdit = {},
            onDelete = {},
        )
    }
}

@Preview(name = "MarkerSheetContent — sin nombre", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerSheetContentFallbackPreview() {
    NothingTheme {
        MarkerSheetContent(
            icon = MarkerIcon.PUNTO,
            name = stringResource(R.string.saved_marker_default_name),
            address = "37,15240, −1,89450",
            onDirections = {},
            onEdit = {},
            onDelete = {},
        )
    }
}
