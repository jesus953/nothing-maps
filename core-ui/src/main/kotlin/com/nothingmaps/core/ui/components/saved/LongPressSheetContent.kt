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
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Contenido de la hoja de pulsación larga (brief §9.1, plan §4): título «Punto marcado» 17sp/500
 * `g95` con la distancia a la derecha si hay fix, dirección (o coordenadas, sin red) en `mono-small`
 * `g57` MAYÚSCULAS, y **los dos botones a la vez**: «Cómo llegar» primario rojo (`ruta`) y «Poner
 * marcador» secundario (`marcador`), ambos flexibles al 50 %. Va dentro de un `NSheet` colapsada
 * (24 dp, handle): eso lo monta quien use este contenido (Explorar, G.7), no este componente.
 */
@Composable
fun LongPressSheetContent(
    address: String?,
    onDirections: () -> Unit,
    onPutMarker: () -> Unit,
    modifier: Modifier = Modifier,
    loadingAddress: Boolean = false,
    distanceLabel: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.saved_marked_point),
                style = NTheme.typography.subtitle,
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (distanceLabel != null) {
                Text(
                    text = distanceLabel.uppercase(),
                    style = NTheme.typography.monoSmall,
                    color = NColors.g57,
                )
            }
        }
        val addressText = when {
            loadingAddress -> stringResource(R.string.saved_resolving_address)
            address != null -> address.uppercase()
            else -> null
        }
        if (addressText != null) {
            Text(
                text = addressText,
                style = NTheme.typography.monoSmall,
                color = NColors.g57,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NButton(
                text = stringResource(R.string.saved_directions),
                onClick = onDirections,
                icon = NIcons.ruta,
                modifier = Modifier.weight(1f),
            )
            NButton(
                text = stringResource(R.string.saved_put_marker),
                onClick = onPutMarker,
                variant = NButtonVariant.SECONDARY,
                icon = NIcons.marcador,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Preview(name = "LongPressSheetContent — con dirección", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun LongPressSheetContentPreview() {
    NothingTheme {
        LongPressSheetContent(
            address = "Calle Las Tiendas, 12",
            distanceLabel = "180 m",
            onDirections = {},
            onPutMarker = {},
        )
    }
}

@Preview(name = "LongPressSheetContent — coordenadas (sin red)", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun LongPressSheetContentCoordsPreview() {
    NothingTheme {
        LongPressSheetContent(
            address = "37,15240, −1,89450",
            onDirections = {},
            onPutMarker = {},
        )
    }
}

@Preview(name = "LongPressSheetContent — resolviendo dirección", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun LongPressSheetContentLoadingPreview() {
    NothingTheme {
        LongPressSheetContent(
            address = null,
            loadingAddress = true,
            onDirections = {},
            onPutMarker = {},
        )
    }
}
