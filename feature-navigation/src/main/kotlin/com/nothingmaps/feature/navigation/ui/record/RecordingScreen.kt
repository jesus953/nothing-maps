package com.nothingmaps.feature.navigation.ui.record

import com.nothingmaps.feature.navigation.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NothingMap
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.rememberNothingMapState
import com.nothingmaps.core.nav.RecordingDest
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.components.composite.nav.MiniSpeedometer
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.feature.navigation.trip.TripSummaryOverlay
import com.nothingmaps.feature.navigation.trip.contentPadding
import com.nothingmaps.feature.navigation.trip.rememberTripSummaryMapHolder
import com.nothingmaps.feature.navigation.trip.summaryMarkers

/** Zoom de la cámara que sigue al usuario mientras graba (norte arriba, como Explorar pero algo más cerca). */
private const val RECORDING_ZOOM = 16.5

/** Registra [RecordingDest] en el `NavHost` de `:app`. [onExit] vuelve a la pestaña «Rutas». */
fun NavGraphBuilder.recordingScreen(onExit: () -> Unit) {
    composable<RecordingDest> {
        val viewModel: RecordingViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    RecordingEffect.Exit -> onExit()
                }
            }
        }
        BackHandler { viewModel.onEvent(RecordingEvent.Back) }
        RecordingScreen(state = state, onEvent = viewModel::onEvent)
    }
}

/**
 * Grabación libre en curso: mapa a sangre que sigue al usuario (norte arriba) con el puck y su cono, y la traza
 * pintándose en vivo con la línea del modo (§5). Arriba, tarjeta negra con el tiempo (h:mm:ss, Doto: dato héroe),
 * la distancia y la velocidad media; la actual, en el mini velocímetro de abajo a la izquierda; abajo
 * «Pausar/Reanudar» y «Terminar» (con confirmación). Pantalla
 * encendida mientras se graba. Al terminar (aquí o desde la notificación), el mismo resumen de la navegación
 * («Ruta terminada») con el recorrido completo encuadrado ([TripSummaryOverlay]).
 */
@Composable
fun RecordingScreen(state: RecordingUiState, onEvent: (RecordingEvent) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val mapState = rememberNothingMapState()
    val summaryHolder = rememberTripSummaryMapHolder()
    val live = state.live
    val tripEnd = state.tripEnd
    val trace = tripEnd?.trace
    var following by remember { mutableStateOf(true) }
    var rootHeightPx by remember { mutableIntStateOf(0) }
    var controlsTopPx by remember { mutableIntStateOf(0) }

    DisposableEffect(live != null) {
        view.keepScreenOn = live != null
        onDispose { view.keepScreenOn = false }
    }
    val hasFix = live?.fix != null
    LaunchedEffect(following, tripEnd == null, hasFix) {
        if (tripEnd != null) return@LaunchedEffect // la cámara la lleva el resumen
        mapState.follow(if (following && hasFix) FollowMode.NorteArriba(RECORDING_ZOOM) else FollowMode.Ninguno)
    }

    val summaryPadding = summaryHolder.contentPadding(trace)
    val routes = when {
        tripEnd != null -> listOfNotNull(trace?.route)
        else -> listOfNotNull(live?.route)
    }
    val markers = if (tripEnd != null) {
        trace.summaryMarkers()
    } else {
        MapMarkers(
            puck = live?.fix?.let { fix ->
                PuckMarker(
                    position = fix.position,
                    accuracyM = fix.accuracyM,
                    headingDeg = live?.headingDeg ?: fix.bearingDeg,
                    speedMps = fix.speedMps,
                    courseDeg = fix.bearingDeg,
                )
            },
        )
    }

    Box(modifier = modifier.fillMaxSize().background(NColors.negro).onGloballyPositioned { rootHeightPx = it.size.height }) {
        NothingMap(
            state = mapState,
            modifier = Modifier.fillMaxSize(),
            routes = routes,
            markers = markers,
            interactive = true,
            contentPadding = if (tripEnd != null) summaryPadding ?: PaddingValues() else PaddingValues(),
            onUserGesture = {
                if (tripEnd != null) summaryHolder.onUserGesture() else following = false
            },
        )

        if (tripEnd != null) {
            TripSummaryOverlay(
                summary = tripEnd,
                mapState = mapState,
                holder = summaryHolder,
                padding = summaryPadding,
                onClose = { onEvent(RecordingEvent.SummaryClosed) },
            )
        } else if (live != null) {
            RecordingCard(
                live = live,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp),
            )
            if (!following) {
                NFab(
                    icon = NIcons.ubicar,
                    contentDescription = stringResource(R.string.rec_follow_location_cd),
                    onClick = { following = true },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                )
            }
            // Mini velocímetro: abajo a la izquierda, justo encima de la hoja de controles (oculto si la velocidad caducó).
            val miniSpeed = live.speedKmh
            if (miniSpeed != null && controlsTopPx > 0 && rootHeightPx > 0) {
                val above = with(LocalDensity.current) { (rootHeightPx - controlsTopPx).coerceAtLeast(0).toDp() }
                MiniSpeedometer(
                    speedKmh = miniSpeed,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = above + 10.dp),
                )
            }
            RecordingControls(
                paused = live.paused,
                confirming = state.confirmFinish,
                onEvent = onEvent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onGloballyPositioned { controlsTopPx = it.boundsInRoot().top.toInt() },
            )
        }
    }
}

/** Tarjeta negra de arriba: tiempo (héroe, Doto), distancia y velocidades (Space Grotesk 600 + etiqueta `section`). */
@Composable
private fun RecordingCard(live: RecordingLiveUi, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.card)
            .background(NColors.negro, NShapes.card)
            .border(1.dp, NColors.g16, NShapes.card)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = (if (live.paused) stringResource(R.string.rec_status_paused) else stringResource(R.string.rec_status_recording)).uppercase(),
                style = NTheme.typography.section,
                color = if (live.paused) NColors.amarillo else NColors.g57,
            )
        }
        DotoText(text = live.time, role = DotoRole.MID, modifier = Modifier.padding(top = 2.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // La velocidad actual va en el mini velocímetro de abajo: aquí no se repite.
            LiveStat(value = live.distance.first, label = live.distance.second)
            LiveStat(value = live.avgSpeed, label = stringResource(R.string.rec_stat_avg_speed))
        }
    }
}

@Composable
private fun LiveStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(text = value, style = NTheme.typography.num, color = NColors.g95)
        Text(
            text = label.uppercase(),
            style = NTheme.typography.section.copy(fontSize = 10.sp),
            color = NColors.g57,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** «Pausar/Reanudar» + «Terminar»; al pulsar «Terminar», la confirmación en la misma hoja. */
@Composable
private fun RecordingControls(paused: Boolean, confirming: Boolean, onEvent: (RecordingEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.sheet)
            .background(NColors.g11, NShapes.sheet)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp),
    ) {
        if (confirming) {
            Text(text = stringResource(R.string.rec_finish_title), style = NTheme.typography.subtitle, color = NColors.g95)
            Text(
                text = stringResource(R.string.rec_finish_body),
                style = NTheme.typography.body2,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NButton(
                    text = stringResource(R.string.rec_continue),
                    onClick = { onEvent(RecordingEvent.FinishCancelled) },
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                NButton(
                    text = stringResource(R.string.rec_finish),
                    onClick = { onEvent(RecordingEvent.FinishConfirmed) },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NButton(
                    text = if (paused) stringResource(R.string.rec_resume) else stringResource(R.string.rec_pause),
                    onClick = { onEvent(if (paused) RecordingEvent.Resume else RecordingEvent.Pause) },
                    variant = NButtonVariant.SECONDARY,
                    modifier = Modifier.weight(1f),
                )
                NButton(
                    text = stringResource(R.string.rec_finish),
                    onClick = { onEvent(RecordingEvent.FinishClicked) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
