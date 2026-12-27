package com.nothingmaps.feature.routes.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.transit.TransitSource
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.composite.routes.TransitLegChain
import com.nothingmaps.core.ui.components.composite.routes.TransitOptionHeadline
import com.nothingmaps.core.ui.components.composite.routes.TransitOptionRow
import com.nothingmaps.core.ui.components.composite.routes.TransitTimeline
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.TransitChainItemUi
import com.nothingmaps.core.ui.model.TransitDetailUi
import com.nothingmaps.core.ui.model.TransitLineUi
import com.nothingmaps.core.ui.model.TransitOptionUi
import com.nothingmaps.core.ui.model.TransitSheetUi
import com.nothingmaps.core.ui.model.TransitStatus
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.feature.routes.R
import kotlinx.coroutines.delay

/**
 * La hoja del planificador con la pestaña «Transporte»: estados (cargando, sin conexión con «Reintentar», sin rutas),
 * la lista de opciones con «Más tarde», o el detalle de una con la línea de tiempo, y siempre el enlace a la fuente de
 * los datos (Transitous lo pide allí donde se enseñen). Va dentro de la hoja `g11`, con su alto acotado por quien la
 * llama: la lista se desplaza dentro.
 */
@Composable
internal fun TransitSheet(
    ui: TransitSheetUi,
    hasEndpoints: Boolean,
    onEvent: (PlannerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Cuenta atrás «en 4 min» recalculada en pantalla, sin red.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(COUNTDOWN_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        val detail = ui.detail
        when {
            !hasEndpoints -> Message(title = stringResource(R.string.planner_transit_need_points))
            detail != null -> TransitDetail(detail = detail, onEvent = onEvent)
            ui.status == TransitStatus.READY -> TransitList(ui = ui, nowMs = now, onEvent = onEvent)
            ui.status == TransitStatus.ERROR -> {
                Message(
                    title = stringResource(R.string.planner_transit_error),
                    hint = stringResource(R.string.planner_transit_error_hint),
                    warning = true,
                )
                NButton(
                    text = stringResource(R.string.planner_retry),
                    onClick = { onEvent(PlannerEvent.TransitRetry) },
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp),
                )
            }
            ui.status == TransitStatus.EMPTY -> {
                Message(
                    title = stringResource(R.string.planner_transit_empty),
                    hint = stringResource(R.string.planner_transit_empty_hint),
                )
                SourceLink()
            }
            else -> Loading()
        }
    }
}

@Composable
private fun TransitList(ui: TransitSheetUi, nowMs: Long, onEvent: (PlannerEvent) -> Unit) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "cabecera") { NSectionHeader(title = stringResource(R.string.planner_transit_leave_now)) }
        items(ui.options, key = { it.id }) { option ->
            TransitOptionRow(
                option = option,
                nowMs = nowMs,
                highlighted = option.id == ui.highlightedId && ui.options.size > 1,
                onClick = { onEvent(PlannerEvent.TransitOptionClicked(option.id)) },
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (ui.canLoadLater || ui.loadingLater || ui.laterFailed) {
            item(key = "mas-tarde") {
                LaterButton(ui = ui, onClick = { onEvent(PlannerEvent.TransitLater) })
            }
        }
        item(key = "fuente") { SourceLink() }
    }
    KeepNewOptionsInView(listState = listState, count = ui.options.size)
}

/** Al llegar las de «Más tarde», que se vea la primera nueva en vez de quedarse el botón abajo del todo. */
@Composable
private fun KeepNewOptionsInView(listState: LazyListState, count: Int) {
    val previous = remember { intArrayOf(count) }
    LaunchedEffect(count) {
        val before = previous[0]
        previous[0] = count
        // Índice `before` = la última de antes (la cabecera es el 0): queda arriba como contexto y las nuevas debajo.
        if (count > before && before > 0) listState.animateScrollToItem(before)
    }
}

@Composable
private fun LaterButton(ui: TransitSheetUi, onClick: () -> Unit) {
    val text = when {
        ui.laterFailed -> stringResource(R.string.planner_transit_later_failed)
        else -> stringResource(R.string.planner_transit_later)
    }
    NButton(
        text = text,
        onClick = onClick,
        variant = NButtonVariant.SECONDARY,
        icon = NIcons.reloj,
        enabled = !ui.loadingLater,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun TransitDetail(detail: TransitDetailUi, onEvent: (PlannerEvent) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 8.dp)) {
        item(key = "cabecera") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NIconButton(
                    icon = NIcons.atras,
                    contentDescription = stringResource(R.string.planner_transit_back_cd),
                    onClick = { onEvent(PlannerEvent.TransitDetailClosed) },
                    size = 48.dp,
                    background = NColors.g11,
                )
                Spacer(modifier = Modifier.width(8.dp))
                TransitOptionHeadline(option = detail.option, modifier = Modifier.weight(1f))
            }
        }
        item(key = "cadena") {
            Column(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) {
                TransitLegChain(items = detail.option.chain)
                Text(
                    text = listOfNotNull(detail.option.transfers, detail.option.walk).joinToString(" · "),
                    style = NTheme.typography.body2,
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item(key = "linea-de-tiempo") {
            TransitTimeline(rows = detail.rows, modifier = Modifier.padding(start = 4.dp, end = 16.dp, top = 16.dp))
        }
        item(key = "fuente") { SourceLink() }
    }
}

@Composable
private fun Message(title: String, hint: String? = null, warning: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
        if (warning) {
            Icon(
                painter = painterResource(NIcons.aviso),
                contentDescription = null,
                tint = NColors.amarillo,
                modifier = Modifier.padding(end = 10.dp, top = 1.dp).size(20.dp),
            )
        }
        Column {
            Text(
                text = title,
                style = NTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                color = NColors.g95,
            )
            if (hint != null) {
                Text(
                    text = hint,
                    style = NTheme.typography.body2,
                    color = NColors.g57,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Cargando: el aviso y dos filas vacías con la forma de una opción (sin animación: nada que gaste). */
@Composable
private fun Loading() {
    Column(modifier = Modifier.fillMaxWidth()) {
        Message(title = stringResource(R.string.planner_transit_loading))
        repeat(2) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Placeholder(width = 96, height = 28)
                Spacer(modifier = Modifier.height(10.dp))
                Placeholder(width = 200, height = 16)
                Spacer(modifier = Modifier.height(8.dp))
                Placeholder(width = 240, height = 12)
            }
        }
    }
}

@Composable
private fun Placeholder(width: Int, height: Int) {
    Box(
        modifier = Modifier
            .size(width.dp, height.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(NColors.g16),
    )
}

/** «Datos de transporte: Transitous» → https://transitous.org/sources/ (lo piden sus condiciones de uso). */
@Composable
private fun SourceLink() {
    val uriHandler = LocalUriHandler.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { runCatching { uriHandler.openUri(TransitSource.URL) } }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stringResource(R.string.planner_transit_source, TransitSource.NAME),
            style = NTheme.typography.body2.copy(fontSize = 12.5.sp, textDecoration = TextDecoration.Underline),
            color = NColors.g57,
        )
    }
}

private const val COUNTDOWN_TICK_MS = 20_000L

// ---- Preview ----

@Preview(name = "TransitSheet — lista, 360 dp", widthDp = 360, heightDp = 520, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun TransitSheetPreview() {
    val option = TransitOptionUi(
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
        departureEpochMs = System.currentTimeMillis() + 4 * 60_000L,
        transfers = "Sin transbordos",
        walk = "450 m a pie",
    )
    NothingTheme {
        TransitSheet(
            ui = TransitSheetUi(
                status = TransitStatus.READY,
                options = listOf(option, option.copy(id = "b", timeRange = "14:36 – 14:47")),
                highlightedId = "a",
                canLoadLater = true,
            ),
            hasEndpoints = true,
            onEvent = {},
        )
    }
}
