package com.nothingmaps.feature.place

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.domain.transit.TransitSource
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.basic.NLineBadge
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta de transporte de la ficha de una parada (como «Salidas» de la referencia), con el mismo patrón que la
 * tarjeta de información: `g11` de radio 20 sobre la hoja negra, cabeceras `section` en `g57`, filas con el texto a
 * 54 dp del borde. Arriba las líneas que paran (chapas por modo, «+N» si son muchas); debajo las próximas salidas
 * con «Actualizar»; al final el enlace a la fuente de los datos (condición de uso de Transitous).
 */
@Composable
internal fun StopTransitCard(transit: StopTransitUi, onEvent: (PlaceSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(NShapes.placeCard)
            .background(NColors.g11, NShapes.placeCard),
    ) {
        val badgeSlot = rememberBadgeSlot(transit.departures.map { it.line.name })
        if (transit.lineGroups.isNotEmpty()) {
            TransitHeader(title = stringResource(R.string.place_transit_lines))
            transit.lineGroups.forEach { group ->
                LineGroupRow(group = group, onShowAll = { onEvent(PlaceSheetEvent.TransitShowAllLines) })
            }
            Spacer(modifier = Modifier.height(10.dp))
            NDivider(modifier = Modifier.padding(horizontal = 20.dp))
        }
        TransitHeader(
            title = stringResource(R.string.place_transit_departures),
            action = if (transit.loading) null else stringResource(R.string.place_transit_refresh),
            actionEnabled = !transit.refreshing,
            onAction = { onEvent(PlaceSheetEvent.TransitRefresh) },
        )
        when {
            transit.loading -> repeat(SKELETON_ROWS) { DepartureSkeletonRow() }
            else -> {
                if (transit.error) ErrorRow(onRetry = { onEvent(PlaceSheetEvent.TransitRefresh) })
                transit.departures.forEach { DepartureRow(it, badgeSlot) }
                if (transit.noDepartures) NoteRow(stringResource(R.string.place_transit_no_departures))
                if (transit.exhausted) NoteRow(stringResource(R.string.place_transit_exhausted))
                if (transit.hiddenDepartures > 0) {
                    MoreRow(
                        text = if (transit.departuresExpanded) {
                            stringResource(R.string.place_transit_show_less)
                        } else {
                            stringResource(R.string.place_transit_show_more, transit.hiddenDepartures)
                        },
                        onClick = { onEvent(PlaceSheetEvent.TransitToggleDepartures) },
                    )
                }
            }
        }
        if (!transit.loading) {
            NDivider(modifier = Modifier.padding(horizontal = 20.dp))
            SourceRow(onClick = { onEvent(PlaceSheetEvent.TransitSourceClicked) })
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** «LÍNEAS», «PRÓXIMAS SALIDAS» en `section` `g57`; acción opcional a la derecha con zona de toque de 48 dp. */
@Composable
private fun TransitHeader(
    title: String,
    action: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
) {
    val locale = Lang.current.locale
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 8.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(locale),
            style = NTheme.typography.section,
            color = NColors.g57,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (action != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(NShapes.chip)
                    .clickable(enabled = actionEnabled, role = Role.Button, onClick = onAction)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = action.uppercase(locale),
                    style = NTheme.typography.section,
                    color = if (actionEnabled) NColors.g95 else NColors.g48,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Icono del modo (20 dp `g57`, como las filas de información) + las chapas, en filas que parten si no caben. */
@Composable
private fun LineGroupRow(group: LineGroupUi, onShowAll: () -> Unit) {
    // Con «+N», toda la fila del grupo despliega el resto: zona de toque holgada sin descuadrar las chapas.
    val showAll = if (group.hidden > 0) {
        val label = stringResource(R.string.place_transit_more_lines, group.hidden)
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = label, onClick = onShowAll)
    } else {
        Modifier.semantics(mergeDescendants = true) {} // TalkBack: «Tranvía, O, 71» de una vez
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(showAll)
            .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Icon(
            painter = painterResource(modeIcon(group.mode)),
            contentDescription = group.modeLabel,
            tint = NColors.g57,
            modifier = Modifier.padding(top = 1.dp).size(20.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            group.lines.forEach { line ->
                NLineBadge(
                    name = line.name,
                    colorArgb = line.colorArgb,
                    textColorArgb = line.textColorArgb,
                    modifier = Modifier.widthIn(max = BADGE_MAX_WIDTH),
                )
            }
            if (group.hidden > 0) {
                // Chapa de contorno como las líneas sin color; el toque lo recoge la fila entera.
                Box(
                    modifier = Modifier
                        .height(22.dp)
                        .defaultMinSize(minWidth = 34.dp)
                        .clip(NShapes.chip)
                        .border(1.dp, NColors.g28, NShapes.chip)
                        .padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "+${group.hidden}",
                        style = NTheme.typography.monoSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        color = NColors.g79,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * «[U6]  Siebenhirten          en 3 min» / «      Andén 2        +2 min 14:26». La chapa va en una columna fija para
 * que los destinos queden alineados; destino y andén cortan con elipsis (nombres largos en alemán o eslovaco).
 */
@Composable
private fun DepartureRow(departure: DepartureUi, badgeSlot: Dp) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = DEPARTURE_ROW_HEIGHT)
            .clearAndSetSemantics { contentDescription = departure.description }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(badgeSlot), contentAlignment = Alignment.CenterStart) {
            NLineBadge(
                name = departure.line.name,
                colorArgb = departure.line.colorArgb,
                textColorArgb = departure.line.textColorArgb,
                modifier = Modifier.widthIn(max = badgeSlot),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = departure.headsign,
                style = NTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp),
                color = if (departure.cancelled) NColors.g57 else NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (departure.platform != null) {
                Text(
                    text = departure.platform,
                    style = NTheme.typography.monoSmall,
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = departure.departsIn,
                style = NTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                color = if (departure.cancelled) NColors.rojo else NColors.g95,
                maxLines = 1,
            )
            if (departure.clock != null || departure.delay != null) {
                Text(
                    text = buildAnnotatedString {
                        departure.delay?.let {
                            withStyle(SpanStyle(color = if (departure.late) NColors.rojo else NColors.g79)) { append(it) }
                            if (departure.clock != null) append("  ")
                        }
                        departure.clock?.let {
                            withStyle(
                                SpanStyle(
                                    color = NColors.g57,
                                    textDecoration = if (departure.cancelled) TextDecoration.LineThrough else null,
                                ),
                            ) { append(it) }
                        }
                    },
                    style = NTheme.typography.monoSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Mientras llega la primera respuesta: filas con la forma de una salida (chapa, destino, hora) en `g20`. */
@Composable
private fun DepartureSkeletonRow() {
    Row(
        modifier = Modifier.fillMaxWidth().height(DEPARTURE_ROW_HEIGHT).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(SKELETON_BADGE_SLOT)) {
            Box(modifier = Modifier.size(width = 34.dp, height = 22.dp).clip(NShapes.chip).background(NColors.g20))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.size(width = 120.dp, height = 12.dp).clip(NShapes.chip).background(NColors.g20))
        Spacer(modifier = Modifier.weight(1f))
        Box(modifier = Modifier.size(width = 48.dp, height = 12.dp).clip(NShapes.chip).background(NColors.g20))
    }
}

/** «Sin conexión · Reintentar»: una fila tocable dentro de la tarjeta; el resto de la ficha sigue igual. */
@Composable
private fun ErrorRow(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onRetry)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(NIcons.aviso),
            contentDescription = null,
            tint = NColors.g57,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = NColors.g79)) { append(stringResource(R.string.place_transit_offline)) }
                withStyle(SpanStyle(color = NColors.g57)) { append(" · ") }
                withStyle(SpanStyle(color = NColors.g95, fontWeight = FontWeight.Medium)) {
                    append(stringResource(R.string.place_transit_retry))
                }
            },
            style = NTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
    }
}

/** Nota en `g57` a la altura de los destinos («Sin salidas próximas»). */
@Composable
private fun NoteRow(text: String) {
    Text(
        text = text,
        style = NTheme.typography.body.copy(fontSize = 14.sp, lineHeight = 19.sp),
        color = NColors.g57,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 14.dp),
    )
}

/** «VER 6 MÁS» / «VER MENOS». */
@Composable
private fun MoreRow(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text.uppercase(Lang.current.locale),
            style = NTheme.typography.section,
            color = NColors.g95,
            maxLines = 1,
        )
    }
}

/** «Datos de transporte: Transitous» (abre la página de fuentes; condición de uso del proveedor). */
@Composable
private fun SourceRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.place_transit_source_prefix))
                append(" ")
                withStyle(SpanStyle(color = NColors.g79, textDecoration = TextDecoration.Underline)) {
                    append(TransitSource.NAME)
                }
            },
            style = NTheme.typography.monoSmall,
            color = NColors.g57,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Ancho de la columna de chapas: el de la chapa más ancha de las salidas a la vista (medida con el mismo estilo que
 * `NLineBadge`), entre 28 y 80 dp; así los destinos quedan alineados sin un hueco enorme junto a «O» o «71».
 */
@Composable
private fun rememberBadgeSlot(names: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = NTheme.typography.monoSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
    return remember(names, density, style) {
        val widest = names.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0
        (with(density) { widest.toDp() } + BADGE_PADDING).coerceIn(BADGE_MIN_SLOT, BADGE_MAX_SLOT)
    }
}

/** Icono del proyecto para cada modo (los de las paradas del mapa); sin iconos de terceros. */
private fun modeIcon(mode: TransitMode): Int = NIcons.poi(
    when (mode) {
        TransitMode.METRO -> PoiCategory.METRO
        TransitMode.TREN -> PoiCategory.TREN
        TransitMode.TRANVIA -> PoiCategory.TRANVIA
        TransitMode.BUS, TransitMode.AUTOCAR -> PoiCategory.BUS
        TransitMode.FERRY -> PoiCategory.FERRY
        TransitMode.TELEFERICO -> PoiCategory.TELEFERICO
        TransitMode.OTRO -> PoiCategory.OTRO
    },
)

private val BADGE_PADDING = 14.dp // 7 + 7 de NLineBadge
private val BADGE_MIN_SLOT = 28.dp
private val BADGE_MAX_SLOT = 80.dp
private val SKELETON_BADGE_SLOT = 44.dp
private val BADGE_MAX_WIDTH = 120.dp
private val DEPARTURE_ROW_HEIGHT = 56.dp
private const val SKELETON_ROWS = 3

// ——— Previews (datos inventados, con la forma de las respuestas grabadas de Viena) ———

internal object StopTransitPreviewData {
    private val u6 = LineBadgeUi("U6", 0xFF9D6830.toInt())
    private val s2 = LineBadgeUi("S2", 0xFF0A79C1.toInt())
    private val tram = LineBadgeUi("71", 0xFFC4161C.toInt())
    private val tramO = LineBadgeUi("O", 0xFFC4161C.toInt())
    private val bus = LineBadgeUi("77A", 0xFF00539F.toInt())
    private val rex = LineBadgeUi("REX 2522")

    val lleno = StopTransitUi(
        lineGroups = listOf(
            LineGroupUi(TransitMode.TRANVIA, "Tranvía", listOf(tramO, tram)),
            LineGroupUi(TransitMode.TREN, "Tren", listOf(s2, LineBadgeUi("S1", 0xFF0A79C1.toInt()), LineBadgeUi("S3", 0xFF0A79C1.toInt()), LineBadgeUi("S4", 0xFF0A79C1.toInt()), LineBadgeUi("S7", 0xFF0A79C1.toInt()), rex, LineBadgeUi("R 2312"), LineBadgeUi("CJX 9")), hidden = 7),
            LineGroupUi(TransitMode.BUS, "Autobús", listOf(bus, LineBadgeUi("N71", 0xFF00539F.toInt()))),
        ),
        departures = listOf(
            DepartureUi(tramO, "Raxstraße/Rudolfshügelgasse", null, "ahora", "14:34", null, false, false, ""),
            DepartureUi(tram, "Börse", "Andén 2", "en 4 min", "14:38", "+2 min", true, false, ""),
            DepartureUi(s2, "Mödling Bahnhof über Wien Meidling", "Andén 1", "en 9 min", "14:43", null, false, false, ""),
            DepartureUi(bus, "Ostbahnhof Bratislava – Petržalka", null, "Cancelado", "14:48", null, false, true, ""),
            DepartureUi(rex, "Bratislava hl.st.", "Andén 12A", "15:52", null, null, false, false, ""),
            DepartureUi(u6, "Siebenhirten", "Andén 2", "en 12 min", "14:46", "+1 min", true, false, ""),
        ),
        hiddenDepartures = 6,
    )
}

@Preview(name = "StopTransitCard — lleno (360 dp)", widthDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun StopTransitCardPreview() {
    NothingTheme { StopTransitCard(StopTransitPreviewData.lleno, onEvent = {}) }
}

@Preview(name = "StopTransitCard — cargando", widthDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun StopTransitCardLoadingPreview() {
    NothingTheme { StopTransitCard(StopTransitUi(loading = true), onEvent = {}) }
}

@Preview(name = "StopTransitCard — sin conexión", widthDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun StopTransitCardErrorPreview() {
    NothingTheme { StopTransitCard(StopTransitUi(error = true), onEvent = {}) }
}
