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
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.viz.DotBar
import com.nothingmaps.core.ui.model.ElevationUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import androidx.compose.ui.unit.sp

/**
 * Bloque de altimetría de la ruta en bici (brief §7.6, §9.4): «ALTIMETRÍA» a la izquierda y
 * «mín – máx M» a la derecha en `section`, [DotBar] 47×7 debajo, y 4 stats en `mono-num`
 * (Space Mono 16sp) con etiqueta `section` a 10sp bajo cada uno: +subida, -bajada, pendiente
 * máxima y km de carril bici.
 */
@Composable
fun ElevationBlock(elevation: ElevationUi, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.section_altimetria).uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
            )
            Text(
                text = stringResource(R.string.altimetry_range, elevation.minLabel, elevation.maxLabel).uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
            )
        }
        DotBar(
            heights = elevation.heights,
            traveledUpTo = elevation.progressColumn,
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ElevationStat(elevation.gainLabel, stringResource(R.string.stat_subida))
            ElevationStat(elevation.lossLabel, stringResource(R.string.stat_bajada))
            ElevationStat(elevation.maxGradeLabel, stringResource(R.string.stat_pendiente))
            ElevationStat(elevation.bikeLaneKmLabel, stringResource(R.string.stat_carril_bici))
        }
    }
}

@Composable
private fun ElevationStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        Text(text = value, style = NTheme.typography.monoNum, color = NColors.g95)
        Text(
            text = label.uppercase(),
            style = NTheme.typography.section.copy(fontSize = 10.sp),
            color = NColors.g57,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Preview(name = "ElevationBlock", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun ElevationBlockPreview() {
    val heights = List(47) { i -> 40f + 30f * kotlin.math.sin(i / 6f) + i * 1.6f }
    NothingTheme {
        ElevationBlock(
            elevation = ElevationUi(
                heights = heights,
                minLabel = "9",
                maxLabel = "117",
                gainLabel = "+312",
                lossLabel = "-198",
                maxGradeLabel = "9%",
                bikeLaneKmLabel = "2,4",
            ),
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
