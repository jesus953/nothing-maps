package com.nothingmaps.feature.navigation.ui.navigation

import com.nothingmaps.feature.navigation.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R as CoreUiR
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.viz.DotBar
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.feature.navigation.trip.TripElevationUi
import com.nothingmaps.feature.navigation.trip.TripEndUi

/**
 * Hoja de fin de ruta (pedido del cliente): sustituye a la hoja de estado al llegar o al cerrar con ≥ 200 m hechos.
 * Anclada al fondo como `NavStatusSheet` (g11, esquinas 24). Título en `subtitle`; los 4 datos como la tarjeta
 * resumen de 09 (`num`, Space Grotesk 600, + etiqueta `section`, brief §9.7) —sin Doto: no es un dato héroe (§4)—.
 * En bici y a pie, cuando llega la altimetría de la traza real: bloque «ALTIMETRÍA» con `DotBar` 47×7 todo en
 * amarillo (todo está recorrido, §7.6) y +subida / −bajada / pendiente máxima en `mono-num`. Si la altimetría
 * no llega o falla, ese bloque no aparece (§14). «Guardar ruta» sigue oculto; solo «Cerrar».
 */
@Composable
fun TripSummarySheet(summary: TripEndUi, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.sheet)
            .background(NColors.g11, NShapes.sheet)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
    ) {
        Text(
            text = if (summary.arrived) stringResource(R.string.trip_arrived) else stringResource(R.string.trip_finished),
            style = NTheme.typography.subtitle,
            color = NColors.g95,
        )
        Text(
            text = stringResource(R.string.trip_summary_title).uppercase(),
            style = NTheme.typography.section,
            color = NColors.g57,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            summary.stats.forEach { (value, label) ->
                Column(horizontalAlignment = Alignment.Start) {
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
        summary.elevation?.let { elevation ->
            NDivider(modifier = Modifier.padding(top = 18.dp))
            TripElevation(elevation, modifier = Modifier.padding(top = 16.dp))
        }
        NButton(
            text = stringResource(R.string.trip_close),
            onClick = onClose,
            variant = NButtonVariant.SECONDARY,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        )
    }
}

@Composable
private fun TripElevation(elevation: TripElevationUi, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(CoreUiR.string.section_altimetria).uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
            )
            Text(
                text = stringResource(CoreUiR.string.altimetry_range, elevation.minLabel, elevation.maxLabel).uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            DotBar(
                heights = elevation.heights,
                width = maxWidth,
                traveledUpTo = elevation.heights.size,   // todo recorrido: todas las columnas en amarillo
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ElevationStat(elevation.gainLabel, stringResource(CoreUiR.string.stat_subida))
            ElevationStat(elevation.lossLabel, stringResource(CoreUiR.string.stat_bajada))
            ElevationStat(elevation.maxGradeLabel, stringResource(CoreUiR.string.stat_pendiente))
        }
    }
}

@Composable
private fun ElevationStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(text = value.uppercase(), style = NTheme.typography.monoNum, color = NColors.g95)
        Text(
            text = label.uppercase(),
            style = NTheme.typography.section.copy(fontSize = 10.sp),
            color = NColors.g57,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Preview(name = "TripSummarySheet — bici con altimetría", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun TripSummarySheetPreview() {
    val heights = List(47) { i -> 40f + 30f * kotlin.math.sin(i / 6f) + i * 1.6f }
    NothingTheme {
        TripSummarySheet(
            summary = TripEndUi(
                arrived = true,
                stats = listOf("12,4" to "km", "48" to "min", "16" to "km/h media", "34" to "km/h máx."),
                elevation = TripElevationUi(heights, "9", "117", "+312 m", "-198 m", "9 %"),
            ),
            onClose = {},
        )
    }
}
