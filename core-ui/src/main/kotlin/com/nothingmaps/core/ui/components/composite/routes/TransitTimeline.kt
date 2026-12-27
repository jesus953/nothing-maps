package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NLineBadge
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.TransitIntermediateStopUi
import com.nothingmaps.core.ui.model.TransitLineUi
import com.nothingmaps.core.ui.model.TransitRailUi
import com.nothingmaps.core.ui.model.TransitTimelineRowUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

private val TIME_W = 48.dp
private val RAIL_W = 28.dp

/** Altura del centro del punto de cada fila: a media altura de la primera línea del nombre (15sp). */
private val NODE_Y = 11.dp
private val RIDE_STROKE = 6.dp

/**
 * Línea de tiempo vertical del detalle de una opción de transporte (como `StepsList` en `09_pasos`, pero en
 * vertical continuo): horas a la izquierda en mono, el trazo en el centro con el color de cada línea (punteado
 * `g57` a pie) y los puntos de parada, y a la derecha nombres de parada, la chapa con «hacia …» y el andén,
 * «3 paradas · 4 min» desplegable con las intermedias, los avisos de la empresa y los tramos a pie.
 */
@Composable
fun TransitTimeline(rows: List<TransitTimelineRowUi>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            when (row) {
                is TransitTimelineRowUi.Endpoint -> EndpointRow(row)
                is TransitTimelineRowUi.Stop -> StopRow(row)
                is TransitTimelineRowUi.Ride -> RideRows(row, key = index)
                is TransitTimelineRowUi.Walk -> NoteRow(row.text, row.above, row.below, icon = NIcons.pie)
                is TransitTimelineRowUi.Transfer -> NoteRow(row.text, row.above, row.below, icon = null)
            }
        }
    }
}

private sealed interface Node {
    data object Origin : Node
    data object Destination : Node
    data class Stop(val colorArgb: Int?) : Node
    data class Small(val colorArgb: Int?) : Node
}

/** Una fila: hora | trazo | contenido, con el trazo a toda la altura de la fila. */
@Composable
private fun TimelineRow(
    above: TransitRailUi?,
    below: TransitRailUi?,
    node: Node?,
    modifier: Modifier = Modifier,
    time: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(modifier = Modifier.width(TIME_W).fillMaxHeight()) { time?.invoke() }
        Rail(above = above, below = below, node = node, modifier = Modifier.width(RAIL_W).fillMaxHeight())
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) { content() }
    }
}

@Composable
private fun Rail(above: TransitRailUi?, below: TransitRailUi?, node: Node?, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2
        val nodeY = if (node != null) NODE_Y.toPx() else size.height / 2
        // Un píxel de más arriba y abajo para que el trazo de dos filas seguidas no deje costura.
        above?.let { segment(it, cx, -1f, nodeY) }
        below?.let { segment(it, cx, nodeY, size.height + 1f) }
        when (node) {
            null -> Unit
            Node.Origin -> {
                drawCircle(NColors.g11, radius = 7.dp.toPx(), center = Offset(cx, nodeY))
                drawCircle(NColors.g95, radius = 5.5.dp.toPx(), center = Offset(cx, nodeY), style = Stroke(3.dp.toPx()))
            }
            Node.Destination -> {
                drawCircle(NColors.rojo, radius = 7.5.dp.toPx(), center = Offset(cx, nodeY))
                drawCircle(NColors.g11, radius = 2.5.dp.toPx(), center = Offset(cx, nodeY))
            }
            is Node.Stop -> {
                drawCircle(NColors.g11, radius = 7.5.dp.toPx(), center = Offset(cx, nodeY))
                drawCircle(railColor(node.colorArgb), radius = 6.dp.toPx(), center = Offset(cx, nodeY), style = Stroke(3.dp.toPx()))
            }
            is Node.Small -> {
                drawCircle(NColors.g11, radius = 2.5.dp.toPx(), center = Offset(cx, nodeY))
            }
        }
    }
}

private fun railColor(argb: Int?): Color = argb?.let { Color(it).copy(alpha = 1f) } ?: NColors.g79

private fun DrawScope.segment(rail: TransitRailUi, cx: Float, from: Float, to: Float) {
    if (to <= from) return
    if (rail.dotted) {
        val r = 2.dp.toPx()
        val step = 7.dp.toPx()
        var y = from + step / 2
        while (y < to) {
            drawCircle(NColors.g57, radius = r, center = Offset(cx, y))
            y += step
        }
    } else {
        drawLine(railColor(rail.colorArgb), Offset(cx, from), Offset(cx, to), strokeWidth = RIDE_STROKE.toPx())
    }
}

@Composable
private fun TimeText(text: String, color: Color = NColors.g95, small: Boolean = false, strike: Boolean = false) {
    Text(
        text = text,
        style = (if (small) NTheme.typography.monoSmall else NTheme.typography.mono.copy(fontSize = 13.sp)).copy(
            textDecoration = if (strike) TextDecoration.LineThrough else TextDecoration.None,
        ),
        color = color,
        maxLines = 1,
        modifier = Modifier.padding(top = if (small) 3.dp else 2.dp),
    )
}

@Composable
private fun StopName(name: String, modifier: Modifier = Modifier, strong: Boolean = true) {
    Text(
        text = name,
        style = NTheme.typography.body.copy(fontSize = 15.sp, fontWeight = if (strong) FontWeight.Medium else FontWeight.Normal),
        color = NColors.g95,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun EndpointRow(row: TransitTimelineRowUi.Endpoint) {
    TimelineRow(
        above = row.above,
        below = row.below,
        node = if (row.destination) Node.Destination else Node.Origin,
        time = { TimeText(row.time) },
    ) {
        StopName(row.name, modifier = Modifier.padding(bottom = if (row.destination) 4.dp else 8.dp))
    }
}

@Composable
private fun StopRow(row: TransitTimelineRowUi.Stop) {
    val boarding = row.line != null
    TimelineRow(
        above = row.above,
        below = row.below,
        node = Node.Stop(row.colorArgb),
        time = {
            Column {
                TimeText(row.time, color = if (row.delay != null) NColors.amarillo else NColors.g95, strike = row.cancelled)
                row.delay?.let { TimeText(it, color = NColors.amarillo, small = true) }
            }
        },
    ) {
        StopName(row.name)
        val line = row.line
        if (line != null) {
            BoardingLine(line = line, toward = row.toward, modifier = Modifier.padding(top = 8.dp))
        }
        if (row.platform != null) {
            Text(
                text = row.platform,
                style = NTheme.typography.body2,
                color = NColors.g57,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (row.cancelled) {
            Text(
                text = TransitText.cancelled().uppercase(),
                style = NTheme.typography.monoSmall.copy(fontWeight = FontWeight.Bold),
                color = NColors.rojo,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Box(modifier = Modifier.height(if (boarding) 6.dp else 8.dp))
    }
}

@Composable
private fun BoardingLine(line: TransitLineUi, toward: String?, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(transitModeIcon(line.mode)),
            contentDescription = TransitText.modeName(line.mode),
            tint = NColors.g79,
            modifier = Modifier.padding(end = 6.dp).size(18.dp),
        )
        NLineBadge(
            name = line.name,
            colorArgb = line.colorArgb,
            textColorArgb = line.textColorArgb,
            modifier = Modifier.widthIn(max = 132.dp),
        )
        if (toward != null) {
            Text(
                text = toward,
                style = NTheme.typography.body.copy(fontSize = 14.sp),
                color = NColors.g79,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun RideRows(row: TransitTimelineRowUi.Ride, key: Int) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    val canExpand = row.intermediate.isNotEmpty()
    val showLabel = stringResource(R.string.transit_show_stops)
    val hideLabel = stringResource(R.string.transit_hide_stops)
    TimelineRow(
        above = row.above,
        below = row.below,
        node = null,
        modifier = if (canExpand) {
            Modifier
                .clickable(role = Role.Button, onClickLabel = if (expanded) hideLabel else showLabel) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) hideLabel else showLabel }
        } else {
            Modifier
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.stopsLabel,
                style = NTheme.typography.body.copy(fontSize = 14.sp),
                color = NColors.g79,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (canExpand) {
                Text(
                    text = (if (expanded) hideLabel else showLabel).uppercase(),
                    style = NTheme.typography.section,
                    color = NColors.g95,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
    if (expanded) {
        row.intermediate.forEach { stop -> IntermediateRow(stop, row) }
    }
    row.alerts.forEach { alert -> AlertRow(alert, row) }
}

@Composable
private fun IntermediateRow(stop: TransitIntermediateStopUi, ride: TransitTimelineRowUi.Ride) {
    val rail = TransitRailUi(ride.colorArgb)
    TimelineRow(
        above = rail,
        below = rail,
        node = Node.Small(ride.colorArgb),
        time = { stop.time?.let { TimeText(it, color = NColors.g57, small = true) } },
    ) {
        Text(
            text = stop.name,
            style = NTheme.typography.body.copy(fontSize = 14.sp),
            color = NColors.g79,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun AlertRow(alert: String, ride: TransitTimelineRowUi.Ride) {
    val rail = TransitRailUi(ride.colorArgb)
    TimelineRow(above = rail, below = rail, node = null) {
        Row(modifier = Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                painter = painterResource(NIcons.aviso),
                contentDescription = stringResource(R.string.transit_alerts_cd),
                tint = NColors.amarillo,
                modifier = Modifier.padding(end = 8.dp, top = 1.dp).size(16.dp),
            )
            Text(
                text = alert,
                style = NTheme.typography.body2,
                color = NColors.g79,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NoteRow(text: String, above: TransitRailUi?, below: TransitRailUi?, icon: Int?, iconSize: Dp = 16.dp) {
    TimelineRow(above = above, below = below, node = null) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = NColors.g57,
                    modifier = Modifier.padding(end = 8.dp).size(iconSize),
                )
            }
            Text(
                text = text,
                style = NTheme.typography.body.copy(fontSize = 14.sp),
                color = NColors.g79,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---- Preview ----

internal val previewTimeline: List<TransitTimelineRowUi> = run {
    val u6 = TransitLineUi("U6", TransitMode.METRO, 0xFF9D6830.toInt())
    val bus = TransitLineUi("FlixBus 911", TransitMode.AUTOCAR, 0xFF73D700.toInt())
    val u6Rail = TransitRailUi(u6.colorArgb)
    val busRail = TransitRailUi(bus.colorArgb)
    listOf(
        TransitTimelineRowUi.Endpoint("14:26", "Tu ubicación", destination = false, above = null, below = TransitRailUi.WALK),
        TransitTimelineRowUi.Walk("A pie · 3 min · 200 m"),
        TransitTimelineRowUi.Stop(
            "14:29", "Wien Westbahnhof", u6.colorArgb, above = TransitRailUi.WALK, below = u6Rail,
            line = u6, toward = "hacia Siebenhirten", platform = "Andén 2",
        ),
        TransitTimelineRowUi.Ride(
            u6.colorArgb, "3 paradas · 4 min",
            listOf(
                TransitIntermediateStopUi("14:31", "Gumpendorfer Straße"),
                TransitIntermediateStopUi("14:32", "Längenfeldgasse"),
            ),
            alerts = listOf("Horario modificado: obras entre Längenfeldgasse y Meidling hasta el 12 de enero."),
            above = u6Rail, below = u6Rail,
        ),
        TransitTimelineRowUi.Stop("14:33", "Bahnhof Meidling", u6.colorArgb, above = u6Rail, below = TransitRailUi.WALK, platform = "Andén 1"),
        TransitTimelineRowUi.Walk("Transbordo · A pie · 4 min · 260 m"),
        TransitTimelineRowUi.Stop(
            "14:45", "Vienna Erdberg (Busterminal VIB)", bus.colorArgb, above = TransitRailUi.WALK, below = busRail,
            line = bus, toward = "hacia Bratislava (Airport)", delay = "+3 min",
        ),
        TransitTimelineRowUi.Ride(bus.colorArgb, "1 parada · 58 min", emptyList(), emptyList(), above = busRail, below = busRail),
        TransitTimelineRowUi.Stop("15:43", "Bratislava, Einsteinova", bus.colorArgb, above = busRail, below = TransitRailUi.WALK),
        TransitTimelineRowUi.Walk("A pie · 6 min · 450 m"),
        TransitTimelineRowUi.Endpoint("15:49", "Hlavné námestie", destination = true, above = TransitRailUi.WALK, below = null),
    )
}

@Preview(name = "TransitTimeline — 360 dp", widthDp = 360, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun TransitTimelinePreview() {
    NothingTheme { TransitTimeline(rows = previewTimeline, modifier = Modifier.padding(16.dp)) }
}
