package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.ModeTabUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Pestañas de modo (brief §7.5, maquetas 04–06): tres celdas iguales, altura 58, radio 16, gap 8;
 * icono del modo 20 dp + tiempo 15sp/600 arriba, [RouteLineSample] 44×10 abajo. Seleccionada: fondo
 * `g95`, texto negro, muestra sobre una pastilla negra de radio 5. Mientras se calcula
 * (`ModeTabUi.timeLabel == null`) se pinta «— min» y la muestra en gris (`alt = true`), como en la
 * maqueta.
 */
@Composable
fun ModeTabs(
    tabs: Map<TravelMode, ModeTabUi>,
    selected: TravelMode,
    onSelected: (TravelMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minShort = stringResource(R.string.min_short)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TravelMode.entries.forEach { mode ->
            val tab = tabs[mode]
            val on = mode == selected
            val calculating = tab?.timeLabel == null
            val bg = if (on) NColors.g95 else NColors.g11
            val fg = if (on) NColors.negro else if (calculating) NColors.g36 else NColors.g95
            val border = if (on) NColors.g95 else NColors.g20
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp)
                    .clip(NShapes.modeTab)
                    .background(bg, NShapes.modeTab)
                    .border(1.dp, border, NShapes.modeTab)
                    .clickable { onSelected(mode) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(modeIcon(mode)),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.padding(end = 6.dp).height(20.dp),
                    )
                    Text(
                        text = tab?.timeLabel ?: "— $minShort",
                        style = NTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        color = fg,
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .then(
                            if (on) {
                                Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(NColors.negro, RoundedCornerShape(5.dp))
                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    RouteLineSample(mode = mode, alt = calculating)
                }
            }
        }
    }
}

private fun modeIcon(mode: TravelMode): Int = when (mode) {
    TravelMode.COCHE -> NIcons.coche
    TravelMode.PIE -> NIcons.pie
    TravelMode.BICI -> NIcons.bici
}

@Preview(name = "ModeTabs — coche seleccionado, resto calculando", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ModeTabsPreview() {
    NothingTheme {
        ModeTabs(
            tabs = mapOf(
                TravelMode.COCHE to ModeTabUi("3 min"),
                TravelMode.PIE to ModeTabUi(null),
                TravelMode.BICI to ModeTabUi(null),
            ),
            selected = TravelMode.COCHE,
            onSelected = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "ModeTabs — bici seleccionado, todo calculado", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ModeTabsCalculatedPreview() {
    NothingTheme {
        ModeTabs(
            tabs = mapOf(
                TravelMode.COCHE to ModeTabUi("12 min"),
                TravelMode.PIE to ModeTabUi("52 min"),
                TravelMode.BICI to ModeTabUi("18 min"),
            ),
            selected = TravelMode.BICI,
            onSelected = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
