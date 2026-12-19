package com.nothingmaps.core.ui.components.composite.routes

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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Cabecera de la hoja del planificador (brief §9.4, maquetas 04–06): minutos en `display-dot 56`
 * («héroe» del brief: único uso de Doto aquí) + «min» 17sp `g57`; a la derecha
 * [RouteLineSample] 48×10 + etiqueta «COCHE / A PIE / BICI» en `section`. Debajo, línea meta
 * («1,5 km · Llegada 10:27 · Tráfico fluido» / «… · +108 m de subida»), ya formateada por el VM.
 */
@Composable
fun RouteSheetHeader(
    minutesLabel: String,
    mode: TravelMode,
    modifier: Modifier = Modifier,
    meta: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                DotoText(text = minutesLabel, role = DotoRole.DISPLAY)
                Text(
                    text = stringResource(R.string.min_short),
                    style = NTheme.typography.subtitle,
                    color = NColors.g57,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                RouteLineSample(mode = mode, w = 48.dp, h = 10.dp)
                Text(
                    text = stringResource(modeLabelRes(mode)).uppercase(),
                    style = NTheme.typography.section,
                    color = NColors.g57,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (meta != null) {
            Text(
                text = meta,
                style = NTheme.typography.body.copy(fontSize = 14.sp),
                color = NColors.g57,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun modeLabelRes(mode: TravelMode): Int = when (mode) {
    TravelMode.COCHE -> R.string.mode_coche
    TravelMode.PIE -> R.string.mode_pie
    TravelMode.BICI -> R.string.mode_bici
}

@Preview(name = "RouteSheetHeader — coche", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun RouteSheetHeaderPreview() {
    NothingTheme {
        RouteSheetHeader(
            minutesLabel = "24",
            mode = TravelMode.COCHE,
            meta = "1,5 km · Llegada 10:27 · Tráfico fluido",
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

@Preview(name = "RouteSheetHeader — bici", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun RouteSheetHeaderBiciPreview() {
    NothingTheme {
        RouteSheetHeader(
            minutesLabel = "18",
            mode = TravelMode.BICI,
            meta = "6,4 km · +108 m de subida",
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
