package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Resumen al llegar en el coche con el estilo de la `TripSummarySheet` del móvil (petición del cliente, DHU 8-oct):
 * título en `subtitle`, «RESUMEN DEL RECORRIDO» en `section` y los 4 datos ([stats]: valor en `num` + etiqueta) en
 * 2×2 (la tarjeta del coche es más estrecha que la hoja del móvil), y «Cerrar» secundario. El mapa de detrás enseña el
 * recorrido entero.
 */
@Composable
fun CarTripSummaryCard(
    title: String,
    sectionLabel: String,
    stats: List<Pair<String, String>>,
    closeLabel: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CAR_CARD_WIDTH,
) {
    Column(
        modifier = modifier
            .width(width)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .border(1.dp, NColors.g16, NShapes.card)
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp),
    ) {
        Text(
            text = title,
            style = NTheme.typography.subtitle,
            color = NColors.g95,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sectionLabel.uppercase(),
            style = NTheme.typography.section,
            color = NColors.g57,
            modifier = Modifier.padding(top = 4.dp),
        )
        stats.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                pair.forEach { (value, label) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = value, style = NTheme.typography.num, color = NColors.g95)
                        Text(
                            text = label.uppercase(),
                            style = NTheme.typography.section.copy(fontSize = 10.sp),
                            color = NColors.g57,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        NButton(
            text = closeLabel,
            onClick = onClose,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        )
    }
}

@Preview(name = "CarTripSummaryCard", widthDp = 320, heightDp = 320, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun CarTripSummaryCardPreview() {
    NothingTheme {
        CarTripSummaryCard(
            title = "Has llegado · Gasolinera",
            sectionLabel = "Resumen del recorrido",
            stats = listOf("2,6" to "km", "1" to "min", "156" to "km/h media", "200" to "km/h máx."),
            closeLabel = "Cerrar",
            onClose = {},
            modifier = Modifier.padding(10.dp),
        )
    }
}
