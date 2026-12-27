package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.PoiCategory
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
 *
 * Con [transitTab] no nulo sale una cuarta celda, «Transporte» (transporte público), que no es un [TravelMode]
 * porque no tiene navegación guiada: [transitSelected] la marca (y entonces [selected] puede ser null) y
 * [onTransitSelected] avisa del toque. Sin ella, las tres de siempre, igual que antes. El tiempo que no cabe en la
 * celda se encoge en vez de partirse; con cuatro celdas el icono baja junto a la muestra para dejarle el ancho
 * entero al tiempo (en 360 dp caben «1 h 27 min» y «13 h 40 min»).
 */
@Composable
fun ModeTabs(
    tabs: Map<TravelMode, ModeTabUi>,
    selected: TravelMode?,
    onSelected: (TravelMode) -> Unit,
    modifier: Modifier = Modifier,
    transitTab: ModeTabUi? = null,
    transitSelected: Boolean = false,
    onTransitSelected: () -> Unit = {},
) {
    val minShort = stringResource(R.string.min_short)
    val compact = transitTab != null
    // Con cuatro celdas la muestra se acorta para que quepa junto al icono.
    val sampleW = if (compact) 36.dp else 44.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TravelMode.entries.forEach { mode ->
            val tab = tabs[mode]
            ModeTabCell(
                icon = modeIcon(mode),
                timeLabel = tab?.timeLabel ?: "— $minShort",
                on = !transitSelected && mode == selected,
                calculating = tab?.timeLabel == null,
                compact = compact,
                onClick = { onSelected(mode) },
                modifier = Modifier.weight(1f),
            ) { calculating -> RouteLineSample(mode = mode, alt = calculating, w = sampleW) }
        }
        if (transitTab != null) {
            val time = transitTab.timeLabel
            ModeTabCell(
                icon = NIcons.poi(PoiCategory.BUS),
                timeLabel = time ?: "— $minShort",
                on = transitSelected,
                calculating = time == null,
                compact = true,
                onClick = onTransitSelected,
                modifier = Modifier.weight(1f),
            ) { calculating -> TransitLineSample(alt = calculating, w = sampleW) }
        }
    }
}

@Composable
private fun ModeTabCell(
    icon: Int,
    timeLabel: String,
    on: Boolean,
    calculating: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sample: @Composable (calculating: Boolean) -> Unit,
) {
    val bg = if (on) NColors.g95 else NColors.g11
    val fg = if (on) NColors.negro else if (calculating) NColors.g36 else NColors.g95
    val border = if (on) NColors.g95 else NColors.g20
    val textStyle = NTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = fg)
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(NShapes.modeTab)
            .background(bg, NShapes.modeTab)
            .border(1.dp, border, NShapes.modeTab)
            .selectable(selected = on, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (compact) {
            // Cuatro celdas (con transporte): el tiempo arriba con todo el ancho y el icono junto a la muestra.
            BasicText(
                text = timeLabel,
                style = textStyle,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp, stepSize = 0.5.sp),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Row(modifier = Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.padding(end = 4.dp).size(16.dp),
                )
                SamplePill(on = on) { sample(calculating) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.padding(end = 6.dp).height(20.dp),
                )
                Text(text = timeLabel, style = textStyle)
            }
            SamplePill(on = on, modifier = Modifier.padding(top = 5.dp)) { sample(calculating) }
        }
    }
}

/** Muestra de la pestaña; en la seleccionada, sobre una pastilla negra de radio 5. */
@Composable
private fun SamplePill(on: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier.then(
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
        content()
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

@Preview(name = "ModeTabs — con transporte, 360 dp", widthDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ModeTabsTransitPreview() {
    NothingTheme {
        ModeTabs(
            tabs = mapOf(
                TravelMode.COCHE to ModeTabUi("1 h 5 min"),
                TravelMode.PIE to ModeTabUi("13 h 40 min"),
                TravelMode.BICI to ModeTabUi("4 h 2 min"),
            ),
            selected = null,
            onSelected = {},
            transitTab = ModeTabUi("1 h 25 min"),
            transitSelected = true,
            modifier = Modifier.padding(16.dp),
        )
    }
}
