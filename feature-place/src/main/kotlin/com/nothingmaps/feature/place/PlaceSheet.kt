package com.nothingmaps.feature.place

import com.nothingmaps.core.i18n.Lang
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.model.OpenState
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.WheelchairAccess
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NChip
import com.nothingmaps.core.ui.components.basic.nDropShadow
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.saved.SaveToListSheet
import com.nothingmaps.core.ui.components.saved.UndoPill
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.SaveListRowUi
import com.nothingmaps.core.ui.model.SaveTargetsUi
import com.nothingmaps.core.ui.model.UndoUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Punto de enganche del slot `placeSheet(placeId, onDirections, onDismiss)` de Explorar (D-19/D-46, G.7): una
 * instancia de [PlaceSheetViewModel] nueva por [placeId] (`hiltViewModel(key = …)`), así que cambiar de lugar sin
 * cerrar la ficha no arrastra el estado del anterior.
 */
@Composable
fun PlaceSheetRoute(
    placeId: String,
    onDirections: (PlannerDest) -> Unit,
    onDismiss: () -> Unit,
    viewModel: PlaceSheetViewModel = hiltViewModel(key = placeId),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(placeId) { viewModel.load(placeId) }
    // Cuenta atrás de las salidas («en 3 min»): se recalcula en pantalla cada 30 s mientras la ficha se ve, SIN red
    // (TransitTick solo vuelve a formatear lo ya cargado). Al volver a la app se pone al día enseguida.
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasTransit = state.transit != null
    LaunchedEffect(hasTransit, lifecycleOwner) {
        if (!hasTransit) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.onEvent(PlaceSheetEvent.TransitTick)
                delay(TRANSIT_TICK_MS)
            }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlaceSheetEffect.Directions -> onDirections(effect.dest)
                is PlaceSheetEffect.ShareText -> {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, effect.text)
                    }
                    context.startActivity(Intent.createChooser(send, null))
                }
                is PlaceSheetEffect.Dial -> context.openExternal(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(effect.number))))
                is PlaceSheetEffect.OpenUrl -> context.openExternal(Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)))
                PlaceSheetEffect.Close -> onDismiss()
            }
        }
    }
    // Con la hoja «Guardar en» abierta, atrás la cierra primero (mismo patrón que el planificador); si no, cierra
    // toda la ficha — PlaceSheetViewModel.onEvent(Dismiss) decide cuál de las dos.
    BackHandler { viewModel.onEvent(PlaceSheetEvent.Dismiss) }

    PlaceSheet(state = state, onEvent = viewModel::onEvent)
}

/** Abre el marcador/navegador; sin app que lo atienda no pasa nada (la ficha no puede romperse por un enlace). */
private fun android.content.Context.openExternal(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Sin navegador/marcador instalado.
    }
}

/**
 * Ficha de lugar (brief §9.3, maqueta `03_lugar`; variante A elegida por el cliente el 7-oct, `docs/bocetos/
 * ficha-variantes.png`) como hoja negra sobre el mapa de Explorar, que ya está centrado en el lugar con su pin. Dentro,
 * como en la referencia: una tarjeta `g11` con el nombre 24 sp, la dirección en `mono-small` MAYÚSCULAS, el estado
 * («Abierto · cierra a las 23:00») y UNA fila de datos (distancia a la izquierda, chips rellenos de categoría a la
 * derecha); debajo la botonera «Cómo llegar» + «Guardar» + «Compartir» (carrusel) y otra tarjeta `g11` con la
 * información de OSM. Se arrastra por el asa o la tarjeta: recogida (tarjeta + botonera), normal (lo que mida, hasta
 * [MAX_SHEET_HEIGHT]) y ampliada (hasta el 88 % de la pantalla); bajándola por debajo de recogida se cierra.
 * La hoja «Guardar en» (estrella → «CAMBIAR») es la misma pieza que el planificador y Guardados (`SaveToListSheet`).
 */
@Composable
fun PlaceSheet(state: PlaceSheetUiState, onEvent: (PlaceSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val screenPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val navInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    // Medidas del contenido (px): todo, y lo que se ve recogida (asa + tarjeta + botonera).
    var contentPx by remember { mutableFloatStateOf(0f) }
    var cardPx by remember { mutableFloatStateOf(0f) }
    var actionsPx by remember { mutableFloatStateOf(0f) }
    val handlePx = with(density) { HANDLE_HEIGHT.toPx() }
    val fullPx = handlePx + contentPx
    val collapsedPx = (handlePx + with(density) { 4.dp.toPx() } + cardPx + actionsPx + navInsetPx).coerceAtMost(fullPx)
    val defaultPx = fullPx.coerceAtMost(with(density) { MAX_SHEET_HEIGHT.toPx() })
    val expandedPx = fullPx.coerceAtMost(screenPx * EXPANDED_FRACTION)
    val anchors = listOf(collapsedPx, defaultPx, expandedPx).distinct().sorted()

    var anchor by remember { mutableStateOf(SheetAnchor.DEFAULT) }
    val height = remember { Animatable(0f) }
    val measured = contentPx > 0f
    fun target(a: SheetAnchor) = when (a) {
        SheetAnchor.COLLAPSED -> collapsedPx
        SheetAnchor.DEFAULT -> defaultPx
        SheetAnchor.EXPANDED -> expandedPx
    }
    // Primera medida: se coloca sin animar; si luego llega más información de OSM, se acompaña con animación.
    LaunchedEffect(measured, collapsedPx, defaultPx, expandedPx) {
        if (!measured) return@LaunchedEffect
        if (height.value == 0f) height.snapTo(target(anchor)) else height.animateTo(target(anchor), SHEET_SPRING)
    }

    fun settle(velocity: Float) {
        scope.launch {
            val h = height.value
            // Cerrar pide estar ya recogida (dos gestos: recoger y luego bajar), salvo que se baje más de la mitad.
            val fromCollapsed = anchor == SheetAnchor.COLLAPSED
            val closeBelow = collapsedPx - with(density) { CLOSE_DRAG.toPx() }
            if (h < collapsedPx * 0.5f || (fromCollapsed && (h < closeBelow || velocity > FLING_VELOCITY))) {
                height.animateTo(0f, tween(180))
                onEvent(PlaceSheetEvent.Dismiss)
                return@launch
            }
            val next = when {
                velocity < -FLING_VELOCITY -> anchors.firstOrNull { it > h + 1f } ?: anchors.last()
                velocity > FLING_VELOCITY -> anchors.lastOrNull { it < h - 1f } ?: anchors.first()
                h < collapsedPx -> collapsedPx
                else -> anchors.minBy { kotlin.math.abs(it - h) }
            }
            anchor = when (next) {
                expandedPx -> if (expandedPx > defaultPx) SheetAnchor.EXPANDED else SheetAnchor.DEFAULT
                defaultPx -> SheetAnchor.DEFAULT
                else -> SheetAnchor.COLLAPSED
            }
            height.animateTo(next, SHEET_SPRING)
        }
    }

    val dragState = rememberDraggableState { delta ->
        scope.launch { height.snapTo((height.value - delta).coerceIn(0f, expandedPx)) }
    }
    val drag = Modifier.draggable(
        state = dragState,
        orientation = Orientation.Vertical,
        onDragStopped = { velocity -> settle(velocity) },
    )
    val sheetHeightDp = with(density) { height.value.toDp() }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .then(if (measured) Modifier.height(sheetHeightDp) else Modifier.heightIn(max = MAX_SHEET_HEIGHT))
                .nDropShadow(shape = NShapes.sheet, blur = 30.dp, offsetY = (-8).dp, color = NColors.negro.copy(alpha = 0.75f))
                .clip(NShapes.sheet)
                .background(NColors.negro, NShapes.sheet),
        ) {
            SheetHandle(
                modifier = drag.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    // Tocar el asa: recogida ↔ normal.
                    anchor = if (anchor == SheetAnchor.COLLAPSED) SheetAnchor.DEFAULT else SheetAnchor.COLLAPSED
                    scope.launch { height.animateTo(target(anchor), SHEET_SPRING) }
                },
            )
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .onSizeChanged { contentPx = it.height.toFloat() }
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .padding(start = 12.dp, end = 12.dp, top = 4.dp)
                        .fillMaxWidth()
                        .onSizeChanged { cardPx = it.height.toFloat() }
                        .clip(NShapes.placeCard)
                        .background(NColors.g11, NShapes.placeCard)
                        .then(drag),
                ) {
                    if (state.loading && state.title.isEmpty()) PlaceHeaderSkeleton() else PlaceHeader(state)
                    PlaceDataRow(state)
                }
                PlaceActions(state = state, onEvent = onEvent, modifier = Modifier.onSizeChanged { actionsPx = it.height.toFloat() })
                // Parada o estación: líneas y próximas salidas, antes de la información de OSM (es lo que se busca ahí).
                state.transit?.let { StopTransitCard(transit = it, onEvent = onEvent, modifier = Modifier.padding(bottom = 12.dp)) }
                PlaceInfoCard(info = state.info, onEvent = onEvent)
            }
        }

        state.toast?.let { toast ->
            UndoPill(
                undo = toast.undo,
                onActionClick = {
                    onEvent(
                        when (toast.action) {
                            PlaceToastAction.CAMBIAR -> PlaceSheetEvent.ChangeListsClicked
                            PlaceToastAction.DESHACER -> PlaceSheetEvent.StarClicked
                        },
                    )
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = sheetHeightDp + 12.dp),
            )
        }

        state.saveTargets?.let { targets ->
            SaveSheetOverlay(targets = targets, onEvent = onEvent, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Alturas de la hoja: recogida (tarjeta + botonera), normal (todo hasta [MAX_SHEET_HEIGHT]) y ampliada (88 % de pantalla). */
private enum class SheetAnchor { COLLAPSED, DEFAULT, EXPANDED }

/** «Handle» 36×4 `g28` a 10 dp del borde, como [com.nothingmaps.core.ui.components.basic.NSheet]; zona de toque de todo el ancho. */
@Composable
private fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(HANDLE_HEIGHT).padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(NColors.g28))
    }
}

/**
 * Nombre 24 sp/500; debajo la dirección en `mono-small` `g79` MAYÚSCULAS con tracking +0.06 em (maqueta 03) y, si se
 * sabe, el estado: «Abierto» (`g95`) o «Cerrado» (`rojo`) + « · cierra a las 23:00» en `g57` (pedido del cliente).
 */
@Composable
private fun PlaceHeader(state: PlaceSheetUiState) {
    val parts = splitSubtitle(state.subtitle)
    val line = state.info.address ?: parts.second ?: parts.first
    val hours = hoursLines(state.info)
    Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
        Text(
            text = state.title,
            style = NTheme.typography.title.copy(fontSize = 24.sp, lineHeight = 28.sp),
            color = NColors.g95,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (line != null) {
            Text(
                text = line.uppercase(Lang.current.locale),
                style = NTheme.typography.monoSmall.copy(letterSpacing = 0.06.em),
                color = NColors.g79,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (hours != null) {
            val (primary, secondary) = hours
            val closed = state.info.openState?.isOpen == false
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = if (closed) NColors.rojo else NColors.g95)) { append(primary) }
                    if (secondary != null) {
                        withStyle(SpanStyle(color = NColors.g57)) {
                            append(" · ")
                            append(secondary.replaceFirstChar { it.lowercase(Lang.current.locale) })
                        }
                    }
                },
                style = NTheme.typography.body.copy(fontSize = 15.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** Mientras llega el lugar: dos barras `g20` donde irán el nombre y la dirección (sin texto «Cargando»). */
@Composable
private fun PlaceHeaderSkeleton() {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
        Box(modifier = Modifier.size(width = 200.dp, height = 22.dp).clip(NShapes.chip).background(NColors.g20))
        Spacer(modifier = Modifier.height(10.dp))
        Box(modifier = Modifier.size(width = 140.dp, height = 10.dp).clip(NShapes.chip).background(NColors.g20))
    }
}

/**
 * La fila «NOTHING PHONE (2) · [12 MP] [ULTRA XDR]» de la referencia: distancia (y altitud) en `mono` a la izquierda y
 * chips rellenos `g57` con la categoría, la cocina y «ACCESIBLE» a la derecha, bajo un separador `g28`. Sin datos no
 * aparece (§14).
 */
@Composable
private fun PlaceDataRow(state: PlaceSheetUiState) {
    val info = state.info
    val category = splitSubtitle(state.subtitle).first
    val left = listOfNotNull(
        state.distance,
        info.elevationM?.let { stringResource(R.string.place_elevation_short, it) },
    ).joinToString(" · ")
    val chips = buildList {
        category?.let { add(it) }
        info.cuisine?.let { add(it.substringBefore(';').substringBefore(',').trim()) }
        if (info.wheelchair == WheelchairAccess.SI) add(stringResource(R.string.place_accessible))
    }.distinctBy { it.lowercase(Lang.current.locale) }
    if (left.isEmpty() && chips.isEmpty()) return
    NDivider(modifier = Modifier.padding(horizontal = 20.dp))
    Row(
        modifier = Modifier.fillMaxWidth().height(DATA_ROW_HEIGHT).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = left.uppercase(Lang.current.locale),
            style = NTheme.typography.mono.copy(fontSize = 15.sp),
            color = NColors.g95,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        chips.forEach { chip ->
            Spacer(modifier = Modifier.width(8.dp))
            NChip(text = chip, modifier = Modifier.height(26.dp))
        }
    }
}

/** «Monumento · Cerro Alto» → (Monumento, Cerro Alto); sin «·», todo es la categoría. */
private fun splitSubtitle(subtitle: String?): Pair<String?, String?> {
    if (subtitle.isNullOrBlank()) return null to null
    val i = subtitle.indexOf(" · ")
    return if (i < 0) subtitle to null else subtitle.substring(0, i) to subtitle.substring(i + 3).takeIf { it.isNotBlank() }
}

/**
 * «Cómo llegar» rojo con `ruta` + «Guardar»/«Guardado» (estrella amarilla si lo está) + «Llamar» si hay teléfono
 * (abre la app de teléfono con el número puesto) + «Compartir»; carrusel.
 */
@Composable
private fun PlaceActions(state: PlaceSheetUiState, onEvent: (PlaceSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NButton(
            text = stringResource(com.nothingmaps.core.ui.R.string.saved_directions),
            onClick = { onEvent(PlaceSheetEvent.Directions) },
            icon = NIcons.ruta,
            enabled = state.canSave,
        )
        NButton(
            text = stringResource(if (state.isSaved) R.string.place_saved else R.string.place_save),
            onClick = { onEvent(PlaceSheetEvent.StarClicked) },
            variant = NButtonVariant.SECONDARY,
            icon = if (state.isSaved) NIcons.estrellaLlena else NIcons.estrella,
            iconTint = if (state.isSaved) NColors.amarillo else null,
            enabled = state.canSave,
        )
        if (state.info.phone != null) {
            NButton(
                text = stringResource(R.string.place_call),
                onClick = { onEvent(PlaceSheetEvent.PhoneClicked) },
                variant = NButtonVariant.SECONDARY,
                icon = NIcons.telefono,
            )
        }
        NButton(
            text = stringResource(R.string.place_share),
            onClick = { onEvent(PlaceSheetEvent.Share) },
            variant = NButtonVariant.SECONDARY,
            icon = NIcons.compartir,
            enabled = state.title.isNotEmpty(),
        )
    }
}

/** Una fila de la tarjeta de información: icono 20 dp `g57`, texto 15 sp con la parte secundaria en `g57` (§9.3). */
private data class InfoRowUi(val icon: Int, val primary: String, val secondary: String? = null, val onClick: (() -> Unit)? = null)

/**
 * Tarjeta de información (brief §9.3, variante A): tarjeta `g11` de radio 20 sobre la hoja negra, solo las filas con
 * dato (§14). Teléfono, web y Wikipedia se pueden tocar (marcador / navegador). El horario va arriba, bajo la
 * dirección; aquí no se repite.
 */
@Composable
private fun PlaceInfoCard(info: PlaceInfoUi, onEvent: (PlaceSheetEvent) -> Unit) {
    val rows = buildInfoRows(info, onEvent)
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(NShapes.placeCard)
            .background(NColors.g11, NShapes.placeCard),
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) NDivider(modifier = Modifier.padding(end = 20.dp), startIndent = 54.dp)
            InfoRow(row)
        }
    }
}

@Composable
private fun InfoRow(row: InfoRowUi) {
    val click = row.onClick
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (click != null) Modifier.clickable(onClick = click) else Modifier)
            .heightIn(min = INFO_ROW_HEIGHT)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(row.icon),
            contentDescription = null,
            tint = NColors.g57,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = buildAnnotatedString {
                append(row.primary)
                if (row.secondary != null) {
                    withStyle(SpanStyle(color = NColors.g57)) { append(" · ${row.secondary}") }
                }
            },
            style = NTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp),
            color = NColors.g95,
            maxLines = INFO_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
    }
}

@Composable
private fun buildInfoRows(info: PlaceInfoUi, onEvent: (PlaceSheetEvent) -> Unit): List<InfoRowUi> = buildList {
    info.address?.let { add(InfoRowUi(NIcons.marcador, it)) }
    info.phone?.let { add(InfoRowUi(NIcons.telefono, it, onClick = { onEvent(PlaceSheetEvent.PhoneClicked) })) }
    info.website?.let { add(InfoRowUi(NIcons.web, displayHost(it), onClick = { onEvent(PlaceSheetEvent.WebsiteClicked) })) }
    info.cuisine?.let { add(InfoRowUi(NIcons.poi(PoiCategory.RESTAURANTE), stringResource(R.string.place_cuisine), it)) }
    info.wheelchair?.let { add(InfoRowUi(NIcons.usuario, stringResource(wheelchairText(it)))) }
    info.elevationM?.let { add(InfoRowUi(NIcons.monte, stringResource(R.string.place_elevation, it))) }
    info.description?.let { add(InfoRowUi(NIcons.pasos, it)) }
    info.wikipediaUrl?.let {
        add(InfoRowUi(NIcons.web, stringResource(R.string.place_wikipedia), displayHost(it), onClick = { onEvent(PlaceSheetEvent.WikipediaClicked) }))
    }
}

private fun wheelchairText(access: WheelchairAccess): Int = when (access) {
    WheelchairAccess.SI -> R.string.place_wheelchair_yes
    WheelchairAccess.PARCIAL -> R.string.place_wheelchair_limited
    WheelchairAccess.NO -> R.string.place_wheelchair_no
}

private fun displayHost(url: String): String =
    runCatching { java.net.URI(url).host }.getOrNull()?.removePrefix("www.") ?: url

/** «Abierto» + «Cierra a las 20:00» (o «Cerrado» + «Abre mañana a las 09:00»); sin interpretar, el texto de OSM. */
@Composable
private fun hoursLines(info: PlaceInfoUi): Pair<String, String?>? {
    if (info.alwaysOpen) return stringResource(R.string.place_open) to stringResource(R.string.place_open_24h)
    val state = info.openState
    if (state == null) return info.hoursRaw?.let { it to null }
    val primary = stringResource(if (state.isOpen) R.string.place_open else R.string.place_closed)
    return primary to nextChangeText(state)
}

@Composable
private fun nextChangeText(state: OpenState): String? {
    val time = state.nextChange?.format(HOUR_FORMAT) ?: return null
    val day: DayOfWeek? = state.nextChangeDay
    return when {
        state.isOpen && day != null -> stringResource(R.string.place_closes_day_at, dayName(day), time)
        state.isOpen && state.nextChangeTomorrow -> stringResource(R.string.place_closes_tomorrow_at, time)
        state.isOpen -> stringResource(R.string.place_closes_at, time)
        day != null -> stringResource(R.string.place_opens_day_at, dayName(day), time)
        state.nextChangeTomorrow -> stringResource(R.string.place_opens_tomorrow_at, time)
        else -> stringResource(R.string.place_opens_at, time)
    }
}

// En el idioma de la interfaz (Lang.current): «martes», «Tuesday», «terça-feira».
private fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Lang.current.locale)

private val HOUR_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val INFO_ROW_HEIGHT = 54.dp
private val DATA_ROW_HEIGHT = 58.dp
private val HANDLE_HEIGHT = 20.dp
private val CLOSE_DRAG = 56.dp
private const val FLING_VELOCITY = 1200f
private const val EXPANDED_FRACTION = 0.88f
private val SHEET_SPRING = spring<Float>(dampingRatio = 0.9f, stiffness = 500f)
private val MAX_SHEET_HEIGHT = 600.dp
private const val INFO_MAX_LINES = 4
private const val TRANSIT_TICK_MS = 30_000L

private fun SaveTargets.toUi() = SaveTargetsUi(
    lists = lists.map { SaveListRowUi(it.id, it.name, it.id in checked) },
    homeChecked = home,
    workChecked = work,
)

@Composable
private fun SaveSheetOverlay(targets: SaveTargets, onEvent: (PlaceSheetEvent) -> Unit, modifier: Modifier = Modifier) {
    var newListDialog by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NColors.negro.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    onEvent(PlaceSheetEvent.Dismiss)
                },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .navigationBarsPadding()
                .padding(top = 20.dp),
        ) {
            Text(
                text = stringResource(com.nothingmaps.core.ui.R.string.saved_save_in),
                style = NTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                color = NColors.g95,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            SaveToListSheet(
                target = targets.toUi(),
                onToggleHome = { onEvent(PlaceSheetEvent.SpecialToggled(SpecialPlace.CASA)) },
                onToggleWork = { onEvent(PlaceSheetEvent.SpecialToggled(SpecialPlace.TRABAJO)) },
                onToggleList = { onEvent(PlaceSheetEvent.ListToggled(it)) },
                onNewList = { newListDialog = true },
                onConfirm = { onEvent(PlaceSheetEvent.ListsConfirmed) },
            )
        }
        if (newListDialog) {
            NewListOverlay(
                onConfirm = { name -> newListDialog = false; onEvent(PlaceSheetEvent.NewList(name)) },
                onDismiss = { newListDialog = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** «+ Nueva lista»: campo con cursor rojo (mismo patrón que `MarkerEditor`/`NSearchBar`), Cancelar y Guardar. No hay
 *  un evento de VM para abrir/cerrar este diálogo (fuera del contrato `PlaceSheetEvent` de plan-guardados.md §2.7):
 *  es estado de presentación puro, igual que el planificador antes de que existiera este encargo. */
@Composable
private fun NewListOverlay(onConfirm: (String) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier = modifier
            .background(NColors.negro.copy(alpha = 0.6f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(20.dp),
        ) {
            Text(
                text = stringResource(com.nothingmaps.core.ui.R.string.saved_new_list),
                style = NTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                color = NColors.g95,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(NShapes.button)
                    .background(NColors.negro, NShapes.button)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_LIST_NAME) },
                    textStyle = NTheme.typography.body.copy(color = NColors.g95),
                    singleLine = true,
                    cursorBrush = SolidColor(NColors.rojo),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_cancel),
                    onClick = onDismiss,
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                NButton(
                    text = stringResource(com.nothingmaps.core.ui.R.string.saved_save),
                    onClick = { name.trim().takeIf { it.isNotEmpty() }?.let(onConfirm) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private const val MAX_LIST_NAME = 40

@Preview(name = "PlaceSheet — sin guardar", widthDp = 412, heightDp = 500, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun PlaceSheetPreview() {
    NothingTheme {
        PlaceSheet(
            state = PlaceSheetUiState(
                title = "Castillo del Cerro",
                subtitle = "Monumento · Cerro Alto",
                distance = "1,2 km",
                isSaved = false,
                canSave = true,
                loading = false,
            ),
            onEvent = {},
        )
    }
}

@Preview(name = "PlaceSheet — guardado con toast", widthDp = 412, heightDp = 500, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun PlaceSheetSavedPreview() {
    NothingTheme {
        PlaceSheet(
            state = PlaceSheetUiState(
                title = "Café Plaza",
                subtitle = "Café · Madrid",
                distance = "350 m",
                isSaved = true,
                canSave = true,
                loading = false,
                toast = PlaceToastUi(UndoUi("Guardado en Favoritos", "CAMBIAR"), PlaceToastAction.CAMBIAR),
            ),
            onEvent = {},
        )
    }
}

@Preview(name = "PlaceSheet — hoja «Guardar en»", widthDp = 412, heightDp = 700, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun PlaceSheetSaveTargetsPreview() {
    NothingTheme {
        PlaceSheet(
            state = PlaceSheetUiState(
                title = "Café Plaza",
                subtitle = "Café · Madrid",
                isSaved = true,
                canSave = true,
                loading = false,
                saveTargets = SaveTargets(
                    place = com.nothingmaps.core.model.Place(
                        id = "osm:N1",
                        name = "Café Plaza",
                        position = com.nothingmaps.core.model.LatLng(40.4169, -3.7035),
                        kind = com.nothingmaps.core.model.PlaceKind.POI,
                    ),
                    lists = listOf(
                        com.nothingmaps.core.model.SavedList(1, "Favoritos", com.nothingmaps.core.model.SavedListKind.FAVORITOS, 1, 0),
                        com.nothingmaps.core.model.SavedList(2, "Quiero ir", com.nothingmaps.core.model.SavedListKind.QUIERO_IR, 0, 1),
                    ),
                    checked = setOf(1L),
                    home = false,
                    work = false,
                ),
            ),
            onEvent = {},
        )
    }
}
