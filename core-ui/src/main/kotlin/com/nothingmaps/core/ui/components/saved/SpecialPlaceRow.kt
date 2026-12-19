package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.SpecialCardUi
import com.nothingmaps.core.ui.model.specialPlaceIcon
import com.nothingmaps.core.ui.model.travelModeIcon
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de Casa/Trabajo (brief §9.8, maqueta 10, solo en la pestaña Favoritos): si [card] no es
 * `null` se pinta como una tarjeta de 112 dp igual que [SavedPlaceCard] (con «FAV», D-44: al poner
 * Casa/Trabajo también entra en Favoritos) pero con el icono fijo `casa`/`marcador` de
 * [specialPlaceIcon] en vez de una categoría de POI; si es `null` (sin definir) se pinta la fila
 * «Añadir casa»/«Añadir trabajo» (54 dp, como [MarkerRow]/[SavedRouteRow]).
 */
@Composable
fun SpecialPlaceRow(
    kind: SpecialPlace,
    card: SpecialCardUi?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDirections: () -> Unit = {},
    thumbnail: @Composable () -> Unit = { DefaultThumbnail() },
    onLongClick: (() -> Unit)? = null,
) {
    if (card == null) {
        AddSpecialRow(kind = kind, onClick = onClick, modifier = modifier)
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(112.dp).clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))) {
            thumbnail()
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(specialPlaceIcon(kind)),
                    contentDescription = null,
                    tint = NColors.g95,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = card.name,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (card.address != null) {
                Text(
                    text = card.address,
                    style = NTheme.typography.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (card.timeLabel != null && card.timeMode != null) {
                    TagChip(text = card.timeLabel, icon = travelModeIcon(card.timeMode))
                }
                TagChip(text = stringResource(R.string.saved_tag_fav), icon = NIcons.estrellaLlena, iconTint = NColors.amarillo)
            }
        }
        Box(
            modifier = Modifier
                .padding(end = 14.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, NColors.rojo, RoundedCornerShape(10.dp))
                .clickable(onClick = onDirections),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(NIcons.ruta),
                contentDescription = stringResource(R.string.cd_saved_directions, card.name),
                tint = NColors.rojo,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AddSpecialRow(kind: SpecialPlace, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (kind == SpecialPlace.CASA) R.string.saved_add_home else R.string.saved_add_work)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(NColors.g11, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(specialPlaceIcon(kind)),
                contentDescription = null,
                tint = NColors.g57,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = NTheme.typography.body,
            color = NColors.g57,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

@Preview(name = "SpecialPlaceRow — Casa definida", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SpecialPlaceRowDefinedPreview() {
    NothingTheme {
        SpecialPlaceRow(
            kind = SpecialPlace.CASA,
            card = SpecialCardUi(
                kind = SpecialPlace.CASA, placeId = "geo:40.41690,-3.70350",
                name = "Casa", address = "Calle Murcia, 14", timeLabel = "7 MIN", timeMode = TravelMode.PIE,
            ),
            onClick = {},
            onDirections = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "SpecialPlaceRow — Trabajo sin definir", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SpecialPlaceRowEmptyPreview() {
    NothingTheme {
        SpecialPlaceRow(kind = SpecialPlace.TRABAJO, card = null, onClick = {}, modifier = Modifier.padding(16.dp))
    }
}
