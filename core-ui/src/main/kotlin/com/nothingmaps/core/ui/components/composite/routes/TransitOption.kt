package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NLineBadge
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.TransitChainItemUi
import com.nothingmaps.core.ui.model.TransitLineUi
import com.nothingmaps.core.ui.model.TransitOptionUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/** Icono del proyecto para un modo de transporte (los de las paradas del mapa, §7.6). */
fun transitModeIcon(mode: TransitMode): Int = when (mode) {
    TransitMode.METRO -> NIcons.poi(PoiCategory.METRO)
    TransitMode.TREN -> NIcons.poi(PoiCategory.TREN)
    TransitMode.TRANVIA -> NIcons.poi(PoiCategory.TRANVIA)
    TransitMode.FERRY -> NIcons.poi(PoiCategory.FERRY)
    TransitMode.TELEFERICO -> NIcons.poi(PoiCategory.TELEFERICO)
    TransitMode.BUS, TransitMode.AUTOCAR, TransitMode.OTRO -> NIcons.poi(PoiCategory.BUS)
}

/**
 * Una opción de la lista de transporte público (la pestaña «Transporte» del planificador), con la misma mano que
 * [RouteSheetHeader] y [AlternativeRow]: la duración en la tipografía de puntos (`mid-dot`, la de la hoja a menor
 * tamaño) con la unidad 15sp `g57`, la franja horaria en mono a la derecha, la cadena de tramos y, debajo,
 * «Sale a las 14:26 de Westbahnhof» con la cuenta atrás («en 4 min», recalculada con [nowMs]), el retraso en
 * amarillo y «Sin transbordos · 650 m a pie». Toda la fila es un objetivo táctil (≥ 48 dp).
 *
 * [highlighted] = es la que se ve en el mapa (fondo `g16`). Cancelada: duración y horas atenuadas y tachadas,
 * con «CANCELADO» en rojo.
 */
@Composable
fun TransitOptionRow(
    option: TransitOptionUi,
    nowMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (highlighted) Modifier.background(NColors.g16, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        TransitOptionHeadline(option)
        Spacer(modifier = Modifier.height(10.dp))
        TransitLegChain(items = option.chain)
        Spacer(modifier = Modifier.height(10.dp))
        TransitDepartureLine(option = option, nowMs = nowMs)
        TransitMetaLine(option = option, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Duración grande + franja horaria (también la cabecera del detalle). */
@Composable
fun TransitOptionHeadline(option: TransitOptionUi, modifier: Modifier = Modifier) {
    val dim = option.cancelled
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Row(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) { contentDescription = option.durationLabel },
            verticalAlignment = Alignment.Bottom,
        ) {
            option.duration.forEachIndexed { i, (value, unit) ->
                Text(
                    text = value,
                    style = NTheme.typography.midDot,
                    color = if (dim) NColors.g48 else NColors.g95,
                    maxLines = 1,
                    modifier = Modifier.padding(start = if (i == 0) 0.dp else 8.dp),
                )
                Text(
                    text = unit,
                    style = NTheme.typography.body.copy(fontSize = 15.sp),
                    color = NColors.g57,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)) {
            if (option.cancelled) {
                Text(
                    text = TransitText.cancelled().uppercase(),
                    style = NTheme.typography.monoSmall.copy(fontWeight = FontWeight.Bold),
                    color = NColors.rojo,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            Text(
                text = option.timeRange,
                style = NTheme.typography.mono.copy(
                    textDecoration = if (dim) TextDecoration.LineThrough else TextDecoration.None,
                ),
                color = if (dim) NColors.g48 else NColors.g79,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TransitDepartureLine(option: TransitOptionUi, nowMs: Long) {
    val departure = option.departure ?: return
    val minutesLeft = Math.floorDiv(option.departureEpochMs - nowMs + 30_000L, 60_000L)
    // La cuenta atrás solo dentro de la hora: después, «Sale a las…» ya dice la hora.
    val countdown = if (!option.cancelled && minutesLeft < 60) {
        TransitText.departsIn(nowMs, option.departureEpochMs, option.departureZoneId)
    } else {
        null
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = departure,
            style = NTheme.typography.body.copy(fontSize = 14.sp),
            color = if (option.cancelled) NColors.g57 else NColors.g79,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (countdown != null) {
            Text(
                text = countdown,
                style = NTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = NColors.g95,
                maxLines = 1,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        option.delay?.let { delay ->
            Text(
                text = delay,
                style = NTheme.typography.mono.copy(fontSize = 13.sp),
                color = NColors.amarillo,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp, top = 1.dp),
            )
        }
    }
}

@Composable
private fun TransitMetaLine(option: TransitOptionUi, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (option.hasAlerts) {
            Icon(
                painter = painterResource(NIcons.aviso),
                contentDescription = stringResource(R.string.transit_alerts_cd),
                tint = NColors.amarillo,
                modifier = Modifier.padding(end = 6.dp).size(14.dp),
            )
        }
        Text(
            text = listOfNotNull(option.transfers, option.walk).joinToString(" · "),
            style = NTheme.typography.body2,
            color = NColors.g57,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * La cadena de tramos: icono de andar + minutos y la chapa de cada línea con el icono de su modo, separados por «›».
 * Parte en varias líneas si no cabe; el «›» va pegado al eslabón de antes, así que una línea acaba en «›» y la
 * siguiente empieza por un eslabón, nunca por «›».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitLegChain(items: List<TransitChainItemUi>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (item) {
                    is TransitChainItemUi.Walk -> WalkChip(item.minutes)
                    is TransitChainItemUi.Ride -> RideChip(item.line)
                }
                if (i < items.lastIndex) {
                    Text(
                        text = "›",
                        style = NTheme.typography.body.copy(fontSize = 16.sp),
                        color = NColors.g48,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WalkChip(minutes: String) {
    val cd = stringResource(R.string.transit_walk_minutes_cd, minutes)
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(NIcons.pie),
            contentDescription = null,
            tint = NColors.g79,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = minutes,
            style = NTheme.typography.monoSmall.copy(fontSize = 12.sp),
            color = NColors.g79,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

@Composable
private fun RideChip(line: TransitLineUi) {
    val cd = "${TransitText.modeName(line.mode)} ${line.name}"
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(transitModeIcon(line.mode)),
            contentDescription = null,
            tint = NColors.g79,
            modifier = Modifier.padding(end = 4.dp).size(16.dp),
        )
        NLineBadge(
            name = line.name,
            colorArgb = line.colorArgb,
            textColorArgb = line.textColorArgb,
            // Nombres largos («FlixBus 911», «REX 22749»): tope de ancho con elipsis dentro de la chapa.
            modifier = Modifier.widthIn(max = 120.dp),
        )
    }
}

/**
 * Muestra 44×10 de la pestaña de transporte (pareja de [com.nothingmaps.core.ui.components.viz.RouteLineSample]):
 * trazo continuo `g79` con dos paradas, porque en el mapa cada tramo lleva el color de su línea.
 */
@Composable
fun TransitLineSample(modifier: Modifier = Modifier, alt: Boolean = false, w: Dp = 44.dp, h: Dp = 10.dp) {
    val color = if (alt) NColors.g36 else NColors.g79
    val description = stringResource(R.string.cd_route_sample_transporte)
    Canvas(modifier = modifier.size(w, h).semantics { contentDescription = description }) {
        val y = size.height / 2
        val start = Offset(3.dp.toPx(), y)
        val end = Offset(size.width - 3.dp.toPx(), y)
        drawLine(color = color, start = start, end = end, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
        val r = 1.3.dp.toPx()
        drawCircle(color = NColors.negro, radius = r, center = start)
        drawCircle(color = NColors.negro, radius = r, center = end)
    }
}

// ---- Previews ----

internal val previewOptionUrbana = TransitOptionUi(
    id = "a",
    duration = listOf("11" to "min"),
    durationLabel = "11 min",
    timeRange = "14:26 – 14:37",
    chain = listOf(
        TransitChainItemUi.Walk("3"),
        TransitChainItemUi.Ride(TransitLineUi("U6", TransitMode.METRO, 0xFF9D6830.toInt())),
        TransitChainItemUi.Walk("4"),
    ),
    departure = "Sale a las 14:29 de Westbahnhof",
    departureEpochMs = 1_000L * 60 * 4,
    transfers = "Sin transbordos",
    walk = "450 m a pie",
)

internal val previewOptionLarga = TransitOptionUi(
    id = "b",
    duration = listOf("1" to "h", "27" to "min"),
    durationLabel = "1 h 27 min",
    timeRange = "14:55 – 16:22",
    chain = listOf(
        TransitChainItemUi.Walk("6"),
        TransitChainItemUi.Ride(TransitLineUi("U3", TransitMode.METRO, 0xFFEF7C00.toInt())),
        TransitChainItemUi.Walk("4"),
        TransitChainItemUi.Ride(TransitLineUi("FlixBus 911", TransitMode.AUTOCAR, 0xFF73D700.toInt())),
        TransitChainItemUi.Ride(TransitLineUi("901", TransitMode.BUS, 0xFFC5C6C6.toInt())),
        TransitChainItemUi.Ride(TransitLineUi("83", TransitMode.BUS, 0xFF007AB8.toInt())),
        TransitChainItemUi.Walk("2"),
    ),
    departure = "Sale a las 15:01 de Wien Stephansplatz",
    departureEpochMs = 1_000L * 60 * 70,
    transfers = "3 transbordos",
    walk = "1,1 km a pie",
    delay = "+3 min",
    hasAlerts = true,
)

@Preview(name = "TransitOptionRow — 360 dp", widthDp = 360, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun TransitOptionRowPreview() {
    NothingTheme {
        Column(modifier = Modifier.padding(8.dp)) {
            TransitOptionRow(option = previewOptionUrbana, nowMs = 0L, onClick = {}, highlighted = true)
            TransitOptionRow(option = previewOptionLarga, nowMs = 0L, onClick = {})
            TransitOptionRow(option = previewOptionUrbana.copy(id = "c", cancelled = true), nowMs = 0L, onClick = {})
        }
    }
}

@Preview(name = "TransitLineSample", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun TransitLineSamplePreview() {
    NothingTheme { TransitLineSample() }
}
