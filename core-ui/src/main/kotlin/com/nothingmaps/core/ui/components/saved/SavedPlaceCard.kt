package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.SavedPlaceCardUi
import com.nothingmaps.core.ui.model.savedPlaceIcon
import com.nothingmaps.core.ui.model.travelModeIcon
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta de un lugar guardado (brief §9.8, maqueta 10): 112 dp de alto, miniatura de mapa 112×112
 * a la izquierda (slot [thumbnail]: D-48 `MapThumbnail`, fuera de este encargo — aquí se pinta un
 * sustituto `g16` con el punto rojo si no se pasa ninguno), icono + nombre 17sp/500, dirección
 * `g57`, tags («N MIN» con el icono del modo, «FAV» con estrella amarilla) y, a la derecha, el
 * icono `ruta` **rojo** que lanza el planificador.
 */
@Composable
fun SavedPlaceCard(
    place: SavedPlaceCardUi,
    onClick: () -> Unit,
    onDirections: () -> Unit,
    modifier: Modifier = Modifier,
    thumbnail: @Composable () -> Unit = { DefaultThumbnail() },
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)),
        ) {
            thumbnail()
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(savedPlaceIcon(place.category)),
                    contentDescription = null,
                    tint = NColors.g95,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = place.name,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (place.address != null) {
                Text(
                    text = place.address,
                    style = NTheme.typography.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (place.timeLabel != null && place.timeMode != null) {
                    TagChip(text = place.timeLabel, icon = travelModeIcon(place.timeMode))
                }
                if (place.isFavorite) {
                    TagChip(text = stringResource(R.string.saved_tag_fav), icon = NIcons.estrellaLlena, iconTint = NColors.amarillo)
                }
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
                contentDescription = stringResource(R.string.cd_saved_directions, place.name),
                tint = NColors.rojo,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Chip de tag interno (brief §9.8: «N MIN» / «FAV»): mismas medidas que `NTag` (§7.5, altura 22, radio 6,
 *  borde `g28`) pero con [iconTint] configurable — `NTag` fija el icono en `g79`, y «FAV» lo necesita amarillo
 *  (§3.2: el amarillo es solo para bici, favoritos y avisos). No se toca `NTag.kt` para no arriesgar a quien
 *  ya lo usa en otras pantallas. */
@Composable
internal fun TagChip(text: String, icon: Int, modifier: Modifier = Modifier, iconTint: Color = NColors.g79) {
    Row(
        modifier = modifier
            .height(22.dp)
            .wrapContentWidth()
            .clip(NShapes.chip)
            .border(1.dp, NColors.g28, NShapes.chip)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, tint = iconTint, modifier = Modifier.size(12.dp))
        Text(text = text.uppercase(), style = NTheme.typography.monoSmall.copy(fontSize = 11.sp), color = NColors.g79)
    }
}

@Composable
internal fun DefaultThumbnail() {
    Box(modifier = Modifier.fillMaxHeight().width(112.dp).background(NColors.g16), contentAlignment = Alignment.Center) {
        Box(modifier = Modifier.size(10.dp).background(NColors.rojo, androidx.compose.foundation.shape.CircleShape))
    }
}

@Preview(name = "SavedPlaceCard — con FAV y tiempo", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedPlaceCardPreview() {
    NothingTheme {
        SavedPlaceCard(
            place = SavedPlaceCardUi(
                placeId = "osm:N1", position = com.nothingmaps.core.model.LatLng(40.4169, -3.7035),
                name = "Café Plaza", address = "Plaza Mayor · Casco antiguo", category = PoiCategory.CAFE,
                timeLabel = "13 MIN", timeMode = TravelMode.PIE, isFavorite = true,
            ),
            onClick = {},
            onDirections = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "SavedPlaceCard — sin tiempo calculado", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedPlaceCardNoTimePreview() {
    NothingTheme {
        SavedPlaceCard(
            place = SavedPlaceCardUi(
                placeId = "geo:37.00000,-1.90000", position = com.nothingmaps.core.model.LatLng(37.0, -1.9),
                name = "Mirador", address = "Cerro Alto", category = PoiCategory.MIRADOR,
                timeLabel = null, timeMode = null, isFavorite = false,
            ),
            onClick = {},
            onDirections = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
