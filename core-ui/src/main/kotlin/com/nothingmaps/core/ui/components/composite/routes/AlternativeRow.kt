package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.model.AlternativeUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de alternativa en coche (brief §9.4): «Alternativa · 4 min · 2,1 km» con muestra gris
 * ([RouteLineSample] `alt = true`) y acción «ELEGIR» (borde `g20`, radio 14, 48 dp).
 */
@Composable
fun AlternativeRow(
    mode: TravelMode,
    alternative: AlternativeUi,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RouteLineSample(mode = mode, alt = true)
            Text(
                text = "${stringResource(R.string.alternative_label)} · ${alternative.timeLabel} · ${alternative.distanceLabel}",
                style = NTheme.typography.body,
                color = NColors.g95,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Box(
            modifier = Modifier
                .height(48.dp)
                .wrapContentWidth()
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, NColors.g20, RoundedCornerShape(14.dp))
                .clickable(onClick = onChoose)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.action_elegir).uppercase(),
                style = NTheme.typography.monoSmall,
                color = NColors.g95,
            )
        }
    }
}

@Preview(name = "AlternativeRow", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun AlternativeRowPreview() {
    NothingTheme {
        AlternativeRow(
            mode = TravelMode.COCHE,
            alternative = AlternativeUi(timeLabel = "4 min", distanceLabel = "2,1 km"),
            onChoose = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
