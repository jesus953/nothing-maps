package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.composite.nav.ManeuverCard
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Navegación del coche con el estilo del móvil (petición del cliente, DHU 8-oct: fuera las tarjetas de Android Auto):
 * arriba la [ManeuverCard] del móvil (matriz de puntos, distancia en Doto, vía y «LUEGO») y debajo una tarjeta con lo
 * de la `NavStatusSheet` del móvil: `cerrar` (salir), hora de llegada en Doto + «LLEGADA», «4 MIN · 2,0 KM» y el
 * `altavoz` que silencia a Hera. Se pinta en la superficie del coche, arriba a la izquierda.
 */
@Composable
fun CarNavPanel(
    kind: ManeuverKind,
    distanceText: String,
    streetName: String?,
    nextKind: ManeuverKind?,
    nextStreetName: String?,
    recalculating: Boolean,
    arrivalTime: String,
    summary: String,
    voiceMuted: Boolean,
    onClose: () -> Unit,
    onVoice: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CAR_CARD_WIDTH,
) {
    val compact = width < CAR_CARD_COMPACT
    Column(modifier = modifier.width(width)) {
        ManeuverCard(
            kind = kind,
            distanceText = distanceText,
            streetName = streetName,
            nextKind = nextKind,
            nextStreetName = nextStreetName,
            recalculating = recalculating,
            width = width,
            car = true,
            compact = compact,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .width(width)
                .clip(NShapes.card)
                .background(NColors.g11, NShapes.card)
                .border(1.dp, NColors.g16, NShapes.card)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NIconButton(
                icon = NIcons.cerrar,
                contentDescription = stringResource(R.string.cd_close),
                onClick = onClose,
                size = 36.dp,
                background = NColors.g20,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    // 30 sp en el coche (36 en el móvil): tarjeta algo más pequeña, cliente 8-oct.
                    Text(text = arrivalTime, style = NTheme.typography.midDot.copy(fontSize = 30.sp), color = NColors.g95)
                    // En pantalla partida no cabe: la hora ya se entiende sola con el resumen debajo.
                    if (!compact) Text(
                        text = stringResource(R.string.section_llegada).uppercase(),
                        style = NTheme.typography.section,
                        color = NColors.g57,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 6.dp, bottom = 5.dp),
                    )
                }
                Text(
                    text = summary,
                    style = NTheme.typography.mono.copy(fontSize = 12.sp),
                    color = NColors.g79,
                    maxLines = 1,
                )
            }
            // En pantalla partida, el altavoz se queda solo en la tira del host (no cabe junto a la hora).
            if (!compact) NIconButton(
                icon = NIcons.altavoz,
                contentDescription = stringResource(R.string.cd_voice_toggle),
                onClick = onVoice,
                size = 36.dp,
                background = NColors.g20,
                tint = if (voiceMuted) NColors.g57 else NColors.g95,
            )
        }
    }
}

@Preview(name = "CarNavPanel", widthDp = 320, heightDp = 300, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun CarNavPanelPreview() {
    NothingTheme {
        CarNavPanel(
            kind = ManeuverKind.LEVE_DERECHA,
            distanceText = "430 m",
            streetName = "Carretera del Almanzora",
            nextKind = ManeuverKind.LLEGADA,
            nextStreetName = "Gasolinera",
            recalculating = false,
            arrivalTime = "02:59",
            summary = "1 MIN · 590 M",
            voiceMuted = false,
            onClose = {},
            onVoice = {},
            modifier = Modifier.padding(10.dp),
        )
    }
}
