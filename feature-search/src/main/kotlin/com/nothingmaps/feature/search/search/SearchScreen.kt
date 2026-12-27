package com.nothingmaps.feature.search.search

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.res.stringResource
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.feature.search.R
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.nothingmaps.feature.search.voice.VoiceRecognizer
import com.nothingmaps.feature.search.voice.VoiceSheet
import com.nothingmaps.feature.search.voice.VoiceState
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.nav.RESULT_PICKED_PLACE_ID
import com.nothingmaps.core.nav.SearchDest
import com.nothingmaps.core.ui.components.composite.NSearchBar
import com.nothingmaps.core.ui.components.composite.NSearchBarMode
import com.nothingmaps.core.ui.components.composite.SuggestionRow
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors

fun NavGraphBuilder.searchScreen(navController: NavController) {
    composable<SearchDest> {
        SearchRoute(
            onOpenPlanner = { dest -> navController.navigate(dest) },
            onReturnPicked = { placeId ->
                navController.previousBackStackEntry?.savedStateHandle?.set(RESULT_PICKED_PLACE_ID, placeId)
                navController.popBackStack()
            },
            onClose = { navController.popBackStack() },
        )
    }
}

@Composable
private fun SearchRoute(
    onOpenPlanner: (com.nothingmaps.core.nav.PlannerDest) -> Unit,
    onReturnPicked: (String) -> Unit,
    onClose: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Voz (boceto F10-B): reconocedor del móvil en la hoja «Escuchando»; sin permiso o sin reconocedor usable, la
    // ventana de voz del sistema (Google), que no necesita nuestro permiso de micro.
    val voice = remember { VoiceRecognizer(context.applicationContext) }
    val voiceState by voice.state.collectAsStateWithLifecycle()
    val voiceLevels by voice.levels.collectAsStateWithLifecycle()
    val voiceSpeaking by voice.speaking.collectAsStateWithLifecycle()
    voice.preferOnline = state.voiceOnline
    DisposableEffect(voice) { onDispose { voice.release() } }
    val systemDialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.let { viewModel.onEvent(SearchEvent.VoiceResult(it)) }
    }
    val openSystemDialog = {
        try {
            systemDialog.launch(VoiceRecognizer.systemDialogIntent(context.getString(R.string.voice_system_prompt)))
        } catch (_: ActivityNotFoundException) {
            // Sin app de voz en el sistema: se queda el teclado.
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice.start() else openSystemDialog()
    }
    val startVoice = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.start()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(Unit) { if (state.voiceOnOpen) startVoice() }
    LaunchedEffect(voiceState) {
        when (val v = voiceState) {
            is VoiceState.Done -> {
                voice.cancel()
                viewModel.onEvent(SearchEvent.VoiceResult(v.text))
            }
            is VoiceState.NotHeard -> viewModel.onEvent(SearchEvent.VoiceNotHeard)
            VoiceState.UseSystemDialog -> {
                voice.cancel()
                openSystemDialog()
            }
            else -> Unit
        }
    }
    val voiceOpen = voiceState is VoiceState.Listening || voiceState is VoiceState.NotHeard
    BackHandler(enabled = voiceOpen) { voice.cancel() }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SearchEffect.OpenPlanner -> onOpenPlanner(effect.dest)
                is SearchEffect.ReturnPicked -> onReturnPicked(effect.placeId)
                SearchEffect.Close -> onClose()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NColors.negro)
            .statusBarsPadding()
            .imePadding(),
    ) {
        NSearchBar(
            mode = NSearchBarMode.EDITABLE,
            autoFocus = !state.voiceOnOpen,
            showMic = true,
            listening = voiceState is VoiceState.Listening,
            onMicClick = { if (voiceState is VoiceState.Listening) voice.stop() else startVoice() },
            query = state.query,
            onQueryChange = { viewModel.onEvent(SearchEvent.QueryChanged(it)) },
            onBackClick = { viewModel.onEvent(SearchEvent.Back) },
            onClearClick = { viewModel.onEvent(SearchEvent.QueryChanged("")) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        )
        state.error?.let { error ->
            // Aviso (§3.3): texto g95 + icono `aviso` amarillo, sin color de error de Material.
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(painter = painterResource(NIcons.aviso), contentDescription = null, tint = NColors.amarillo)
                Spacer(modifier = Modifier.width(8.dp))
                Text(error, color = NColors.g95)
            }
        }
        // Qué `placeId` ya se han visto: solo los realmente nuevos animan el título letra a letra;
        // uno que ya estaba y solo cambia de posición se recoloca con `animateItem`, sin reanimarse.
        var seenPlaceIds by remember { mutableStateOf(emptySet<String>()) }
        LaunchedEffect(state.suggestions) {
            seenPlaceIds = seenPlaceIds + state.suggestions.map { it.placeId }
        }
        val autoPick = state.autoPick
        if (autoPick != null) {
            Text(
                text = stringResource(R.string.voice_autopick_hint).uppercase(),
                style = NTheme.typography.section,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
            )
        }
        LazyColumn {
            items(state.suggestions, key = { it.placeId }) { suggestion ->
                val isNew = remember(suggestion.placeId) { suggestion.placeId !in seenPlaceIds }
                val picked = autoPick?.placeId == suggestion.placeId
                // El fundido de entrada ahora lo hace el propio título letra a letra; aquí solo
                // queda animar la recolocación (reordenado) y la salida de la lista.
                Column(
                    modifier = Modifier
                        .animateItem(
                            placementSpec = androidx.compose.animation.core.tween(200),
                            fadeOutSpec = androidx.compose.animation.core.tween(150),
                        )
                        .then(if (picked) Modifier.background(NColors.g11) else Modifier),
                ) {
                    SuggestionRow(
                        icon = suggestion.icon,
                        iconTint = suggestion.iconTint,
                        title = suggestion.title,
                        matchRanges = suggestion.match,
                        subtitle = suggestion.subtitle,
                        distance = suggestion.distance,
                        animateEntrance = isNew,
                        onClick = { viewModel.onEvent(SearchEvent.SuggestionClicked(suggestion.placeId)) },
                    )
                    if (picked) AutoPickBar(autoPick!!)
                }
            }
        }
    }
        if (voiceOpen) {
            VoiceSheet(
                state = voiceState,
                // Sin nivel del reconocedor (el del dispositivo no lo manda), mientras hablas la onda va a media altura.
                level = (voiceLevels.lastOrNull() ?: 0f).let { if (it < 0.05f && voiceSpeaking) SPEAKING_LEVEL else it },
                onMicClick = { if (voiceState is VoiceState.Listening) voice.stop() else voice.start() },
                onExample = { text ->
                    voice.cancel()
                    viewModel.onEvent(SearchEvent.VoiceResult(text))
                },
                onDismiss = { voice.cancel() },
            )
        }
    }
}

/**
 * Barra de la cuenta atrás de la voz (petición del cliente): 3 dp en `rojo` bajo la opción más indicada, de lado a lado,
 * que se vacía en [AutoPickUi.durationMs]; al acabar, el ViewModel navega a esa opción.
 */
@Composable
private fun AutoPickBar(pick: AutoPickUi) {
    val progress = remember(pick.placeId) { Animatable(1f) }
    LaunchedEffect(pick.placeId) {
        progress.animateTo(0f, tween(durationMillis = pick.durationMs.toInt(), easing = LinearEasing))
    }
    Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(NColors.g20)) {
        Box(modifier = Modifier.fillMaxWidth(progress.value).height(3.dp).background(NColors.rojo))
    }
}

/** Nivel de la onda mientras se habla cuando el reconocedor no informa del volumen. */
private const val SPEAKING_LEVEL = 0.6f
