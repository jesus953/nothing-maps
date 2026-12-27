package com.nothingmaps.feature.navigation.ui.record

import com.nothingmaps.feature.navigation.R
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.text.font.FontWeight
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.nav.RecordDest
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.basic.NSheet
import com.nothingmaps.core.ui.components.basic.NSheetState
import com.nothingmaps.core.ui.components.composite.NBottomBar
import com.nothingmaps.core.ui.components.composite.NBottomBarItem
import com.nothingmaps.core.ui.components.saved.UndoPill
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.feature.navigation.trip.TripRowUi

/** Registra [RecordDest] (pestaña «Rutas») en el `NavHost` de `:app`. */
fun NavGraphBuilder.recordScreen(
    onOpenRecording: () -> Unit,
    onOpenTrip: (String) -> Unit,
    onExplore: () -> Unit,
    onSaved: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    composable<RecordDest> {
        val viewModel: RecordViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    RecordEffect.OpenRecording -> onOpenRecording()
                    is RecordEffect.OpenTrip -> onOpenTrip(effect.id)
                }
            }
        }
        RecordScreen(state = state, onEvent = viewModel::onEvent, onExplore = onExplore, onSaved = onSaved, onSettings = onSettings)
    }
}

/**
 * Pestaña «Rutas»: grabar un recorrido libre (sin destino ni ruta) y, debajo, los recorridos del historial
 * (tocar uno abre su resumen). Dos botones grandes con el icono del modo y su muestra de línea (§5): bici en guiones
 * amarillos, a pie en puntos rojos. Antes de grabar se pide el permiso de ubicación (y el de notificaciones, para la
 * notificación persistente, §10.5). Con una grabación en curso, arriba una fila para volver a ella; con una
 * navegación en curso no se puede grabar (una sola sesión de ubicación a la vez).
 *
 * G.6 (opción A): una pulsación larga en un recorrido abre su hoja con «Ponerle nombre» (o «Cambiar nombre»),
 * «Quitar de guardadas» si ya tenía nombre y «Borrar» (con «DESHACER» 5 s). El resumen del recorrido no cambia.
 */
@Composable
fun RecordScreen(
    state: RecordUiState,
    onEvent: (RecordEvent) -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
    onSaved: () -> Unit = {},
    onSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    // Permisos encadenados (revisión): primero ubicación y, en su respuesta, notificaciones; después se graba. Dos
    // peticiones a la vez hacen que Android descarte una.
    var pendingEvent by remember { mutableStateOf<RecordEvent?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Sin notificaciones también se graba (el servicio sigue; solo no se ve la notificación).
        pendingEvent?.let(onEvent)
        pendingEvent = null
    }
    val askNotificationsThenRun: (RecordEvent) -> Unit = { event ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingEvent = event
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onEvent(event)
        }
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val event = pendingEvent
        if (event != null && result.values.any { it }) {
            askNotificationsThenRun(event)
        } else {
            pendingEvent = null
            Toast.makeText(context, context.getString(R.string.rec_no_location_permission), Toast.LENGTH_SHORT).show()
        }
    }
    val withPermissions: (RecordEvent) -> Unit = { event ->
        val hasLocation = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasLocation) {
            askNotificationsThenRun(event)
        } else {
            pendingEvent = event
            locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    val start: (TravelMode) -> Unit = { mode -> withPermissions(RecordEvent.Start(mode)) }

    Box(modifier = modifier.fillMaxSize().background(NColors.negro)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
        ) {
            item {
                Text(text = stringResource(com.nothingmaps.core.ui.R.string.tab_rutas), style = NTheme.typography.title, color = NColors.g95)
                Text(
                    text = stringResource(R.string.rec_subtitle),
                    style = NTheme.typography.body2,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            val recovery = state.recovery
            if (recovery != null) {
                item {
                    RecoveryCard(
                        recovery = recovery,
                        onContinue = { withPermissions(RecordEvent.RecoverContinue) },
                        onFinish = { onEvent(RecordEvent.RecoverFinish) },
                        onDiscard = { onEvent(RecordEvent.RecoverDiscard) },
                        modifier = Modifier.padding(top = 20.dp),
                    )
                }
            }
            val recordingMode = state.recordingMode
            if (recordingMode != null) {
                item {
                    RecordingInProgressRow(
                        mode = recordingMode,
                        time = state.recordingTime,
                        paused = state.recordingPaused,
                        onClick = { onEvent(RecordEvent.OpenRecording) },
                        modifier = Modifier.padding(top = 20.dp),
                    )
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RecordModeButton(
                            mode = TravelMode.BICI,
                            label = stringResource(R.string.rec_mode_bike),
                            icon = NIcons.bici,
                            enabled = !state.navigationActive,
                            onClick = { start(TravelMode.BICI) },
                            modifier = Modifier.weight(1f),
                        )
                        RecordModeButton(
                            mode = TravelMode.PIE,
                            label = stringResource(R.string.rec_mode_walk),
                            icon = NIcons.pie,
                            enabled = !state.navigationActive,
                            onClick = { start(TravelMode.PIE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (state.navigationActive) {
                    item {
                        Text(
                            text = stringResource(R.string.rec_blocked_by_navigation),
                            style = NTheme.typography.body2,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }
            item {
                NSectionHeader(title = stringResource(R.string.trips_header).uppercase(), modifier = Modifier.padding(top = 28.dp, bottom = 4.dp))
            }
            if (state.tripsLoaded && state.trips.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.trips_empty),
                        style = NTheme.typography.body2,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            items(state.trips, key = { it.id }) { row ->
                SwipeToDeleteRow(onDelete = { onEvent(RecordEvent.TripSwiped(row.id)) }) {
                    TripRow(
                        row = row,
                        onClick = { onEvent(RecordEvent.OpenTrip(row.id)) },
                        onLongClick = { onEvent(RecordEvent.TripLongPressed(row.id)) },
                    )
                }
            }
        }

        NBottomBar(
            items = listOf(
                NBottomBarItem(NIcons.mapa, stringResource(com.nothingmaps.core.ui.R.string.tab_explorar)),
                NBottomBarItem(NIcons.ruta, stringResource(com.nothingmaps.core.ui.R.string.tab_rutas)),
                NBottomBarItem(NIcons.estrella, stringResource(com.nothingmaps.core.ui.R.string.tab_guardados)),
                NBottomBarItem(NIcons.usuario, stringResource(com.nothingmaps.core.ui.R.string.tab_tu)),
            ),
            selectedIndex = 1,
            onSelected = { index ->
                when (index) {
                    0 -> onExplore()
                    2 -> onSaved()
                    3 -> onSettings()
                }
            },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
        )

        state.undo?.let { undo ->
            UndoPill(
                undo = undo,
                onActionClick = { onEvent(RecordEvent.UndoClicked) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp),
            )
        }

        state.tripMenu?.let { menu ->
            BackHandler { onEvent(RecordEvent.TripMenuDismissed) }
            // Velo sobre la lista: tocar fuera cierra la hoja.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NColors.negro.copy(alpha = 0.6f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onEvent(RecordEvent.TripMenuDismissed) },
                    ),
            )
            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            NSheet(
                state = NSheetState.COLLAPSED,
                collapsedHeight = (if (menu.row.saved) TRIP_MENU_SAVED_HEIGHT else TRIP_MENU_HEIGHT) + bottomInset,
                modifier = Modifier.align(Alignment.BottomStart),
            ) {
                TripMenuContent(
                    row = menu.row,
                    onName = { onEvent(RecordEvent.NameClicked) },
                    onUnsave = { onEvent(RecordEvent.UnsaveClicked) },
                    onDelete = { onEvent(RecordEvent.DeleteClicked) },
                )
            }
        }

        state.nameDialog?.let { dialog ->
            TripNameDialog(
                dialog = dialog,
                onConfirm = { onEvent(RecordEvent.NameConfirmed(it)) },
                onDismiss = { onEvent(RecordEvent.NameDialogDismissed) },
            )
        }
    }
}

private val TRIP_MENU_HEIGHT = 190.dp
private val TRIP_MENU_SAVED_HEIGHT = 248.dp

/**
 * Hoja de la pulsación larga en un recorrido (G.6): cabecera como la fila (disco del modo, título y datos, muestra de
 * la línea) y las acciones. «Ponerle nombre» primario con la estrella (§8); «Borrar» y «Quitar de guardadas»
 * secundarios y solo con texto (§8 no tiene papelera, como en la hoja del marcador).
 */
@Composable
private fun TripMenuContent(row: TripRowUi, onName: () -> Unit, onUnsave: () -> Unit, onDelete: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(NColors.g16),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painter = painterResource(modeIcon(row.mode)), contentDescription = null, tint = NColors.g95, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(text = row.title, style = NTheme.typography.subtitle, color = NColors.g95, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = row.subtitle.uppercase(),
                    style = NTheme.typography.monoSmall,
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            RouteLineSample(mode = row.mode)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NButton(
                text = if (row.saved) stringResource(R.string.trip_rename) else stringResource(R.string.trip_give_name),
                onClick = onName,
                icon = NIcons.estrella,
                modifier = Modifier.weight(1.4f),
            )
            NButton(text = stringResource(R.string.trip_delete), onClick = onDelete, variant = NButtonVariant.SECONDARY, modifier = Modifier.weight(1f))
        }
        if (row.saved) {
            NButton(
                text = stringResource(R.string.trip_unsave),
                onClick = onUnsave,
                variant = NButtonVariant.SECONDARY,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
    }
}

/**
 * Diálogo del nombre (G.6): tarjeta negra con borde `g20`; el campo con el estilo de la app (fondo `g11`, borde
 * `g20`, cursor rojo, como el buscador) con el nombre actual seleccionado para reescribirlo de una vez; «Guardar»
 * primario (inactivo con el campo vacío) y «Cancelar» secundario. «Listo» del teclado también guarda.
 */
@Composable
private fun TripNameDialog(dialog: TripNameDialogUi, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember(dialog.tripId) {
        mutableStateOf(TextFieldValue(dialog.initialName, selection = TextRange(0, dialog.initialName.length)))
    }
    val canSave = cleanTripName(value.text).isNotEmpty()
    val focusRequester = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .clip(NShapes.card)
                .background(NColors.negro, NShapes.card)
                .border(1.dp, NColors.g20, NShapes.card)
                .padding(20.dp),
        ) {
            Text(
                text = if (dialog.renaming) stringResource(R.string.trip_rename) else stringResource(R.string.trip_save_title),
                style = NTheme.typography.subtitle,
                color = NColors.g95,
            )
            Text(
                text = stringResource(R.string.trip_save_hint),
                style = NTheme.typography.body2,
                modifier = Modifier.padding(top = 4.dp),
            )
            Box(
                modifier = Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(NShapes.button)
                    .background(NColors.g11, NShapes.button)
                    .border(1.dp, NColors.g20, NShapes.button)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.text.isEmpty()) {
                    Text(text = stringResource(R.string.trip_name_hint), style = NTheme.typography.body, color = NColors.g57)
                }
                BasicTextField(
                    value = value,
                    onValueChange = { new ->
                        value = if (new.text.length <= MAX_TRIP_NAME_LENGTH) new else new.copy(text = new.text.take(MAX_TRIP_NAME_LENGTH))
                    },
                    textStyle = NTheme.typography.body.copy(color = NColors.g95),
                    singleLine = true,
                    cursorBrush = SolidColor(NColors.rojo),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSave) onConfirm(value.text) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                // Dentro del diálogo (su propia ventana): así el campo ya existe cuando se pide el foco.
                LaunchedEffect(dialog.tripId) { runCatching { focusRequester.requestFocus() } }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NButton(text = stringResource(R.string.trip_cancel), onClick = onDismiss, variant = NButtonVariant.SECONDARY, modifier = Modifier.weight(1f))
                NButton(text = stringResource(R.string.trip_save), onClick = { onConfirm(value.text) }, enabled = canSave, modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Grabación interrumpida (el sistema cerró la app mientras grababa): seguir, terminar y guardar, o descartar.
 * Mismo estilo que la fila de grabación en curso; «Descartar» en texto `g57` para que no compita.
 */
@Composable
private fun RecoveryCard(
    recovery: RecoveryUi,
    onContinue: () -> Unit,
    onFinish: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.rec_interrupted), style = NTheme.typography.subtitle, color = NColors.g95)
                Text(
                    text = "${recovery.title} · ${recovery.detail}".uppercase(),
                    style = NTheme.typography.monoSmall,
                    color = NColors.g57,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            RouteLineSample(mode = recovery.mode)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NButton(text = stringResource(R.string.rec_continue), onClick = onContinue, variant = NButtonVariant.SECONDARY, modifier = Modifier.weight(1f))
            NButton(text = stringResource(R.string.rec_finish), onClick = onFinish, modifier = Modifier.weight(1f))
        }
        Text(
            text = stringResource(R.string.rec_discard),
            style = NTheme.typography.body2,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 10.dp)
                .clickable(onClick = onDiscard)
                .padding(8.dp),
        )
    }
}

/** Botón grande de modo: icono, nombre y la muestra de la línea con la que se pintará la traza (§5). */
@Composable
private fun RecordModeButton(
    mode: TravelMode,
    label: String,
    icon: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = if (enabled) NColors.g95 else NColors.g36
    Column(
        modifier = modifier
            .height(132.dp)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape).background(NColors.g16),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(icon), contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        }
        Column {
            Text(text = label, style = NTheme.typography.subtitle, color = content)
            RouteLineSample(mode = mode, alt = !enabled, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun RecordingInProgressRow(mode: TravelMode, time: String, paused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(if (paused) NColors.g57 else NColors.rojo))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (paused) stringResource(R.string.rec_notification_paused) else stringResource(R.string.rec_status_recording),
                style = NTheme.typography.subtitle,
                color = NColors.g95,
            )
            Text(text = time, style = NTheme.typography.monoSmall, color = NColors.g57, modifier = Modifier.padding(top = 2.dp))
        }
        RouteLineSample(mode = mode)
    }
}

@Composable
private fun SwipeToDeleteRow(onDelete: () -> Unit, content: @Composable () -> Unit) {
    // Deslizar a la izquierda borra (petición del cliente, 8-oct), además de la pulsación larga → «Borrar». Al pasar
    // el umbral asoma el rojo con «Borrar»; al soltar se borra y sale la píldora DESHACER de 5 s.
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onDelete()
            value == SwipeToDismissBoxValue.EndToStart
        },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Píldora roja «✕ Borrar» a la derecha sobre negro (no un bloque rojo): aparece y crece con el gesto.
            val shown = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val p = if (shown) (state.progress * 2.5f).coerceIn(0f, 1f) else 0f
            Box(
                modifier = Modifier.fillMaxSize().background(NColors.negro).padding(end = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = p
                            scaleX = 0.8f + 0.2f * p
                            scaleY = 0.8f + 0.2f * p
                        }
                        .height(40.dp)
                        .clip(NShapes.pill)
                        .background(NColors.rojo, NShapes.pill)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(NIcons.cerrar),
                        contentDescription = null,
                        tint = NColors.blanco,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.trip_delete),
                        style = NTheme.typography.body.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        color = NColors.blanco,
                    )
                }
            }
        },
    ) {
        Box(modifier = Modifier.background(NColors.negro)) { content() }
    }
}

/**
 * Fila de 54 dp (§9.8 «Rutas guardadas»): icono del modo en disco g11, título (el nombre si es una ruta guardada) +
 * datos y la muestra de la línea. Tocar abre el resumen; la pulsación larga, sus opciones (G.6), con vibración corta.
 */
@Composable
private fun TripRow(row: TripRowUi, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,   // con su vibración corta (la pone `combinedClickable`)
                onLongClickLabel = stringResource(R.string.trip_options_label),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(NColors.g11),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(modeIcon(row.mode)), contentDescription = null, tint = NColors.g95, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(text = row.title, style = NTheme.typography.body, color = NColors.g95, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = row.subtitle.uppercase(),
                style = NTheme.typography.monoSmall,
                color = NColors.g57,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RouteLineSample(mode = row.mode)
    }
}

internal fun modeIcon(mode: TravelMode): Int = when (mode) {
    TravelMode.BICI -> NIcons.bici
    TravelMode.PIE -> NIcons.pie
    TravelMode.COCHE -> NIcons.coche
}
