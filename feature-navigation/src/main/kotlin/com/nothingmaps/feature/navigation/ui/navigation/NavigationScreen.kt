package com.nothingmaps.feature.navigation.ui.navigation

import com.nothingmaps.feature.navigation.R
import androidx.compose.ui.res.stringResource
import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.map.RadarPin
import com.nothingmaps.core.ui.components.composite.nav.RadarPill
import com.nothingmaps.core.ui.components.composite.nav.SpeedLimitSign
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NavArrowMarker
import com.nothingmaps.core.map.NavCamera
import com.nothingmaps.core.map.NothingMap
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.rememberNothingMapState
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.nav.NavigationDest
import com.nothingmaps.core.ui.components.composite.nav.ContextPill
import com.nothingmaps.core.ui.components.composite.nav.ManeuverCard
import com.nothingmaps.core.ui.components.composite.nav.MiniSpeedometer
import com.nothingmaps.core.ui.components.composite.nav.NavStatusSheet
import com.nothingmaps.core.ui.components.composite.nav.Speedometer
import com.nothingmaps.core.ui.components.composite.nav.WarningPill
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.icons.NIcons

/** Registra `NavigationDest` en el `NavHost` de `:app` (plan §2.6). */
fun NavGraphBuilder.navigationScreen(onOpenSteps: () -> Unit, onExit: () -> Unit) {
    composable<NavigationDest> {
        val viewModel: NavigationViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsState()
        val context = LocalContext.current
        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    NavUiEffect.OpenSteps -> onOpenSteps()
                    NavUiEffect.Exit -> onExit()
                    is NavUiEffect.DebugMessage -> Toast.makeText(context, effect.text, Toast.LENGTH_SHORT).show()
                }
            }
        }
        // Atrás = «Cerrar»: para la sesión (servicio y GPS) y enseña el resumen o sale. Sin esto el servicio seguía vivo.
        BackHandler { viewModel.onEvent(NavUiEvent.Back) }
        NavigationScreen(state = state, onEvent = viewModel::onEvent)
    }
}

/**
 * Pantalla de navegación guiada de los 3 modos (T6.3, brief §9.5/§9.6, maquetas 07/08): mapa a
 * sangre con la cámara de [NavCamera] (rumbo arriba siempre; solo el coche se inclina), tarjeta de
 * maniobra + fila «LUEGO», aviso/píldora contextual, velocímetro (coche/bici) y la hoja de estado
 * anclada al fondo. Un gesto del usuario sobre el mapa suelta la cámara ([NavUiEvent.MapMovedByUser]);
 * el FAB `brujula` la recupera ([NavUiEvent.Recenter]). La hoja de estado, al llegar, ya muestra
 * «Has llegado» en la tarjeta y, al llegar o al cerrar con ≥ 200 m hechos, la hoja de estado se sustituye por el
 * resumen del recorrido ([TripSummarySheet]).
 *
 * Resumen con traza ([TripEndUi.trace], los tres modos): el mapa deja de seguir y hace un zoom out animado, norte arriba, que
 * encuadra toda la traza recorrida, con márgenes que dejan libres la hoja, la barra de estado (o la tarjeta «Has
 * llegado») y los FABs. La traza va con la línea §5 del modo, con el punto de salida y el pin del final (§7.3); el
 * usuario puede mover y hacer zoom (gestos o FABs); `brujula` vuelve a encuadrar la traza. Si el usuario no ha tocado
 * el mapa, se reencuadra cuando la hoja crece (llega la altimetría).
 *
 * Depuración (solo builds depurables, D-13): pulsación larga en la tarjeta de maniobra = ubicación simulada sí/no;
 * pulsación larga en la hora de llegada = desvío lateral de 60 m durante 12 s.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavigationScreen(state: NavigationUiState, onEvent: (NavUiEvent) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val mapState = rememberNothingMapState()

    val finished = state.tripEnd != null
    val trace = state.tripEnd?.trace

    // Zonas tapadas en el resumen (px en la raíz): se miden para que el encuadre de la traza las deje libres.
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var cardBottomPx by remember { mutableIntStateOf(0) }
    var sheetTopPx by remember { mutableIntStateOf(0) }
    var fabsLeftPx by remember { mutableIntStateOf(0) }
    var fitRequest by remember { mutableIntStateOf(0) }
    var fittedRequest by remember { mutableIntStateOf(-1) }
    var movedSinceFit by remember { mutableStateOf(false) }
    val cardVisible = state.maneuverKind != null && (!finished || state.arrived)
    val tracePadding: PaddingValues? = if (trace != null && sheetTopPx > 0 && rootSize.height > 0) {
        with(density) {
            PaddingValues(
                top = maxOf(statusBarPx, if (cardVisible) cardBottomPx else 0).toDp(),
                bottom = (rootSize.height - sheetTopPx).coerceAtLeast(0).toDp(),
                end = if (fabsLeftPx > 0) (rootSize.width - fabsLeftPx).coerceAtLeast(0).toDp() else 0.dp,
            )
        }
    } else {
        null
    }

    // Pantalla siempre encendida durante la navegación guiada (brief §9.5/§10.5); con el resumen ya no hace falta.
    DisposableEffect(finished) {
        view.keepScreenOn = !finished
        onDispose { view.keepScreenOn = false }
    }

    // POST_NOTIFICATIONS al iniciar (brief §10.5, T6.2): sin la Activity no se puede pedir desde el
    // servicio; se pide aquí, al entrar en la pantalla que arranca la sesión.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(Unit) { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    // Entrada: la ruta entera (como se acababa de ver en el planificador) antes de que llegue la flecha. Sin esto el
    // MapView nuevo enseñaba su cámara por defecto, el mundo, hasta el primer fix y luego saltaba a la calle (vídeo
    // del 7-oct). Con la cámara ya colocada, el seguimiento entra desde aquí con su transición suave. Va antes del
    // efecto de seguimiento para colocarse primero.
    val entryRoute = state.routesOnMap.firstOrNull()
    var entryShown by remember { mutableStateOf(false) }
    LaunchedEffect(entryRoute?.id) {
        if (entryShown || trace != null || entryRoute == null || entryRoute.geometry.size < 2) return@LaunchedEffect
        entryShown = true
        mapState.fit(RouteGeometry(entryRoute.geometry).bounds(), paddingDp = ENTRY_FIT_MARGIN_DP, animate = false, northUp = true)
    }

    LaunchedEffect(state.mode, state.speedKmh, state.cameraFollowing, state.zoomOverrideDelta, trace != null) {
        if (state.cameraFollowing && trace == null) {
            val base = NavCamera.followFor(state.mode, state.speedKmh)
            mapState.follow(base.copy(zoom = base.zoom + state.zoomOverrideDelta))
        } else {
            mapState.follow(FollowMode.Ninguno)
        }
    }

    // Zoom out a toda la traza (después del efecto de seguimiento: primero se suelta la cámara).
    LaunchedEffect(trace, tracePadding, fitRequest) {
        if (trace == null || tracePadding == null) return@LaunchedEffect
        if (movedSinceFit && fitRequest == fittedRequest) return@LaunchedEffect // no pisar lo que movió el usuario
        mapState.follow(FollowMode.Ninguno)
        mapState.fit(trace.bounds, paddingDp = TRACE_FIT_MARGIN_DP, animate = true, northUp = true)
        movedSinceFit = false
        fittedRequest = fitRequest
    }
    val zoomTraceBy: (Double) -> Unit = { delta ->
        val camera = mapState.camera.value
        movedSinceFit = true
        mapState.moveTo(camera.target, camera.zoom + delta, camera.bearing, camera.pitch)
    }

    val markers = if (trace != null) {
        MapMarkers(origin = trace.start, destination = trace.end)
    } else MapMarkers(
        puck = if (state.mode != TravelMode.COCHE && state.puckPosition != null) {
            PuckMarker(state.puckPosition, state.puckAccuracyM, state.puckBearingDeg)
        } else {
            null
        },
        navArrow = if (state.mode == TravelMode.COCHE && state.puckPosition != null) {
            NavArrowMarker(state.puckPosition, state.puckBearingDeg ?: 0f)
        } else {
            null
        },
        radars = remember(state.radarCameras) { state.radarCameras.map { RadarPin(it) } },
    )
    val routes = remember(trace, state.routesOnMap) { if (trace != null) listOf(trace.route) else state.routesOnMap }

    Box(modifier = modifier.fillMaxSize().onGloballyPositioned { rootSize = it.size }) {
        NothingMap(
            state = mapState,
            modifier = Modifier.fillMaxSize(),
            routes = routes,
            markers = markers,
            interactive = true,
            labelScale = 1.05f, // brief §9.5: "etiquetas del mapa un 5% mayores" en navegación.
            contentPadding = tracePadding ?: PaddingValues(),
            onUserGesture = {
                if (trace != null) movedSinceFit = true
                onEvent(NavUiEvent.MapMovedByUser)
            },
        )

        state.maneuverKind?.takeIf { !finished || state.arrived }?.let { kind ->
            ManeuverCard(
                kind = kind,
                distanceText = state.distanceText,
                streetName = state.streetName,
                nextKind = state.nextManeuverKind,
                nextStreetName = state.nextStreetName,
                recalculating = state.recalculating,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .offset(x = 12.dp, y = 8.dp)
                    .onGloballyPositioned { cardBottomPx = it.boundsInRoot().bottom.toInt() }
                    .combinedClickable(
                        onClick = { onEvent(NavUiEvent.CardClicked) },
                        onLongClick = if (state.debugControls) {
                            { onEvent(NavUiEvent.DebugToggleSimulation) }
                        } else {
                            null
                        },
                    ),
            )
        }

        // Radar (F10) en el sitio del aviso: tiene prioridad sobre las incidencias. Justo debajo de la tarjeta de
        // maniobra (8 dp), midiendo dónde acaba: con la fila «LUEGO» la tarjeta mide más que en la maqueta y a y=130
        // la píldora se montaba encima.
        val pillY = with(density) { if (cardVisible && cardBottomPx > 0) cardBottomPx.toDp() + 8.dp else 130.dp }
        val radarText = state.radarText
        if (radarText != null && !finished) {
            RadarPill(
                text = radarText,
                overLimit = state.radarOverLimit,
                modifier = Modifier.align(Alignment.TopStart).offset(x = 12.dp, y = pillY),
            )
        } else {
            state.warning?.let { warning ->
                WarningPill(
                    text = warning,
                    modifier = Modifier.align(Alignment.TopStart).offset(x = 12.dp, y = pillY),
                )
            }
        }

        // En el resumen (con traza) los botones van por encima de la hoja; si no, la hoja tapaba el «−».
        val summaryFabs = trace != null && sheetTopPx > 0 && rootSize.height > 0
        Column(
            modifier = Modifier
                .align(if (summaryFabs) Alignment.BottomEnd else Alignment.CenterEnd)
                .padding(
                    end = 16.dp,
                    bottom = if (summaryFabs) with(density) { (rootSize.height - sheetTopPx).toDp() } + 16.dp else 0.dp,
                )
                .onGloballyPositioned { fabsLeftPx = it.boundsInRoot().left.toInt() },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (trace != null) {
                // Resumen con traza: la cámara es libre; `brujula` vuelve a encuadrar todo el recorrido.
                NFab(icon = NIcons.brujula, contentDescription = stringResource(R.string.cd_fit_trace), onClick = { fitRequest++ })
                NFab(icon = NIcons.masZoom, contentDescription = stringResource(R.string.cd_zoom_in), onClick = { zoomTraceBy(1.0) })
                NFab(icon = NIcons.menosZoom, contentDescription = stringResource(R.string.cd_zoom_out), onClick = { zoomTraceBy(-1.0) })
            } else {
                NFab(icon = NIcons.brujula, contentDescription = stringResource(R.string.cd_heading_up), onClick = { onEvent(NavUiEvent.Recenter) })
                NFab(icon = NIcons.masZoom, contentDescription = stringResource(R.string.cd_zoom_in), onClick = { onEvent(NavUiEvent.ZoomIn) })
                NFab(icon = NIcons.menosZoom, contentDescription = stringResource(R.string.cd_zoom_out), onClick = { onEvent(NavUiEvent.ZoomOut) })
            }
        }

        if (!finished && state.mode == TravelMode.COCHE) {
            state.speedKmh?.let { speed ->
                val limit = state.radarLimitKmh ?: state.speedLimitKmh
                Speedometer(
                    speedKmh = speed,
                    speedLimitKmh = limit,
                    modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, bottom = 110.dp),
                )
                // Señal de límite junto al velocímetro (boceto F10-A).
                limit?.let {
                    SpeedLimitSign(
                        limitKmh = it,
                        modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 88.dp, bottom = 121.dp),
                    )
                }
            }
        }
        if (!finished && state.mode != TravelMode.COCHE) {
            // Bici y a pie: píldora contextual y, debajo, el mini velocímetro, justo encima de la hoja de estado
            // (medida; hasta medirla, el mismo hueco de 110 dp que el velocímetro del coche).
            val bottomModifier = if (sheetTopPx > 0 && rootSize.height > 0) {
                val above = with(density) { (rootSize.height - sheetTopPx).coerceAtLeast(0).toDp() }
                Modifier.padding(start = 16.dp, bottom = above + 10.dp)
            } else {
                Modifier.navigationBarsPadding().padding(start = 16.dp, bottom = 110.dp)
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).then(bottomModifier),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.contextPillText?.let { text -> ContextPill(text = text) }
                state.miniSpeedKmh?.let { speed -> MiniSpeedometer(speedKmh = speed) }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned { sheetTopPx = it.boundsInRoot().top.toInt() },
        ) {
            val tripEnd = state.tripEnd
            if (tripEnd != null) {
                TripSummarySheet(summary = tripEnd, onClose = { onEvent(NavUiEvent.SummaryClosed) })
            } else {
                // Voz de Hera (F10, NavVoice): el `altavoz` la silencia en este viaje.
                NavStatusSheet(
                    arrivalTime = state.arrivalTime,
                    summary = state.summary,
                    onClose = { onEvent(NavUiEvent.Close) },
                    showVoiceButton = true,
                    voiceMuted = state.voiceMuted,
                    onVoiceClick = { onEvent(NavUiEvent.VoiceToggled) },
                    onArrivalLongClick = if (state.debugControls) {
                        { onEvent(NavUiEvent.DebugInjectDetour) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** Margen (dp) del encuadre de la traza sobre el área libre (el mismo que el de las rutas del planificador). */
private const val TRACE_FIT_MARGIN_DP = 36

/** Margen (dp) de la vista de la ruta entera con la que entra la navegación. */
private const val ENTRY_FIT_MARGIN_DP = 48
