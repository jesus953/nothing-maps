package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.feature.navigation.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NothingMapState
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.navigation.ui.navigation.TripSummarySheet

/**
 * Lo que el resumen de fin de ruta necesita recordar sobre el mapa: zonas tapadas (hoja, FABs), peticiones de
 * encuadre y si el usuario ha movido el mapa desde el último. Es el mismo comportamiento del resumen de la
 * navegación (`NavigationScreen`), empaquetado para la grabación libre y el historial.
 */
@Stable
class TripSummaryMapHolder internal constructor() {
    internal var rootSize by mutableStateOf(IntSize.Zero)
    internal var sheetTopPx by mutableIntStateOf(0)
    internal var fabsLeftPx by mutableIntStateOf(0)
    internal var fitRequest by mutableIntStateOf(0)
    internal var fittedRequest by mutableIntStateOf(-1)
    internal var movedSinceFit by mutableStateOf(false)

    /** Para `NothingMap.onUserGesture`: tras un gesto ya no se reencuadra solo. */
    fun onUserGesture() {
        movedSinceFit = true
    }
}

@Composable
fun rememberTripSummaryMapHolder(): TripSummaryMapHolder = remember { TripSummaryMapHolder() }

/**
 * `contentPadding` del mapa con el resumen: deja libres la barra de estado, la hoja y los FABs. null hasta medirlos
 * (entonces aún no se encuadra) o sin traza.
 */
@Composable
fun TripSummaryMapHolder.contentPadding(trace: TripTraceUi?): PaddingValues? {
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    if (trace == null || sheetTopPx <= 0 || rootSize.height <= 0) return null
    return with(density) {
        PaddingValues(
            top = statusBarPx.toDp(),
            bottom = (rootSize.height - sheetTopPx).coerceAtLeast(0).toDp(),
            end = if (fabsLeftPx > 0) (rootSize.width - fabsLeftPx).coerceAtLeast(0).toDp() else 0.dp,
        )
    }
}

/** Marcadores del resumen: punto de salida y pin rojo del final (§7.3). */
fun TripTraceUi?.summaryMarkers(): MapMarkers = this?.let { MapMarkers(origin = it.start, destination = it.end) } ?: MapMarkers()

/**
 * Capa del resumen sobre un `NothingMap` a pantalla completa (va en el mismo `Box`, encima del mapa): hoja
 * [TripSummarySheet] al fondo y, con traza, los FABs (brújula = volver a encuadrar, más/menos zoom) y el zoom out
 * animado, norte arriba, a toda la traza. Quien pinta el mapa le pasa `routes = listOf(trace.route)`,
 * `markers = trace.summaryMarkers()`, `contentPadding = holder.contentPadding(trace)` y
 * `onUserGesture = holder::onUserGesture`.
 */
@Composable
fun TripSummaryOverlay(
    summary: TripEndUi,
    mapState: NothingMapState,
    holder: TripSummaryMapHolder,
    padding: PaddingValues?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trace = summary.trace
    LaunchedEffect(trace, padding, holder.fitRequest) {
        if (trace == null || padding == null) return@LaunchedEffect
        if (holder.movedSinceFit && holder.fitRequest == holder.fittedRequest) return@LaunchedEffect
        mapState.follow(FollowMode.Ninguno)
        mapState.fit(trace.bounds, paddingDp = SUMMARY_FIT_MARGIN_DP, animate = true, northUp = true)
        holder.movedSinceFit = false
        holder.fittedRequest = holder.fitRequest
    }
    val zoomBy: (Double) -> Unit = { delta ->
        val camera = mapState.camera.value
        holder.movedSinceFit = true
        mapState.moveTo(camera.target, camera.zoom + delta, camera.bearing, camera.pitch)
    }

    // Altura real de la hoja: los botones van SIEMPRE por encima de ella (antes, centrados, la hoja tapaba el «−»).
    var sheetHeightPx by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(modifier = modifier.fillMaxSize().onGloballyPositioned { holder.rootSize = it.size }) {
        if (trace != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = with(density) { sheetHeightPx.toDp() } + 16.dp)
                    .onGloballyPositioned { holder.fabsLeftPx = it.boundsInRoot().left.toInt() },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NFab(icon = NIcons.brujula, contentDescription = stringResource(R.string.cd_fit_trace), onClick = { holder.fitRequest++ })
                NFab(icon = NIcons.masZoom, contentDescription = stringResource(R.string.cd_zoom_in), onClick = { zoomBy(1.0) })
                NFab(icon = NIcons.menosZoom, contentDescription = stringResource(R.string.cd_zoom_out), onClick = { zoomBy(-1.0) })
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned {
                    holder.sheetTopPx = it.boundsInRoot().top.toInt()
                    sheetHeightPx = it.size.height
                },
        ) {
            TripSummarySheet(summary = summary, onClose = onClose)
        }
    }
}

/** Margen (dp) del encuadre de la traza sobre el área libre (el mismo que el del resumen de la navegación). */
private const val SUMMARY_FIT_MARGIN_DP = 36
