package com.nothingmaps.feature.search.voice

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.ui.components.basic.nDropShadow
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.components.viz.DotWave
import com.nothingmaps.core.ui.theme.NothingTheme
import com.nothingmaps.feature.search.R

/**
 * Hoja «Escuchando» (boceto F10-B, `docs/bocetos/radares-voz.png`): 560 dp desde abajo, fondo `g11`, sección
 * «ESCUCHANDO · ES-ES · SIN CONEXIÓN», texto parcial 26 sp centrado (la última palabra en `g48` con cursor rojo),
 * onda en matriz de puntos de 30×9 que sigue el nivel de voz, micro rojo de 76 dp con halo («TOCA PARA PARAR») y
 * ejemplos en chips de contorno. Detrás, la pantalla de Buscar atenuada.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceSheet(
    state: VoiceState,
    level: Float,
    onMicClick: () -> Unit,
    onExample: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listening = state is VoiceState.Listening
    val onDevice = when (state) {
        is VoiceState.Listening -> state.onDevice
        is VoiceState.NotHeard -> state.onDevice
        else -> false
    }
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = SEARCH_BAR_BOTTOM)
                .background(NColors.negro.copy(alpha = 0.65f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(SHEET_HEIGHT)
                .nDropShadow(shape = NShapes.sheet, blur = 30.dp, offsetY = (-8).dp, color = NColors.negro.copy(alpha = 0.75f))
                .clip(NShapes.sheet)
                .background(NColors.g11, NShapes.sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.padding(top = 10.dp).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(NColors.g28))
            Text(
                text = stringResource(
                    when {
                        !listening -> R.string.voice_section_not_heard
                        onDevice -> R.string.voice_section_offline
                        else -> R.string.voice_section_online
                    },
                ).uppercase(),
                style = NTheme.typography.section,
                modifier = Modifier.padding(top = 26.dp),
            )
            if (state is VoiceState.NotHeard) {
                Text(
                    text = stringResource(R.string.voice_mic_blocked_hint),
                    style = NTheme.typography.body.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    color = NColors.g57,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 30.dp, start = 30.dp, end = 30.dp).height(70.dp),
                )
            } else {
                PartialText(
                    text = when (state) {
                        is VoiceState.Listening -> state.partial
                        is VoiceState.Done -> state.text
                        else -> ""
                    },
                    listening = listening,
                    modifier = Modifier.padding(top = 30.dp, start = 30.dp, end = 30.dp).height(70.dp),
                )
            }
            DotWave(level = if (listening) level else 0f, modifier = Modifier.padding(top = 10.dp))
            Spacer(modifier = Modifier.height(34.dp))
            MicButton(active = listening, onClick = onMicClick)
            Text(
                text = stringResource(if (listening) R.string.voice_tap_to_stop else R.string.voice_tap_to_retry).uppercase(),
                style = NTheme.typography.section,
                modifier = Modifier.padding(top = 16.dp),
            )
            FlowRow(
                modifier = Modifier.padding(top = 30.dp, start = 20.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EXAMPLES.forEach { res ->
                    val text = stringResource(res)
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, NColors.g20, RoundedCornerShape(16.dp))
                            .clickable { onExample(text) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = tr(es = "«$text»", en = "“$text”", pt = "“$text”", ptPt = "«$text»"), style = NTheme.typography.body.copy(fontSize = 13.5.sp), color = NColors.g79)
                    }
                }
            }
        }
    }
}

/** Texto reconocido: lo firme en `g95` y la última palabra (aún cambiando) en `g48`, con el cursor rojo 2×24. */
@Composable
private fun PartialText(text: String, listening: Boolean, modifier: Modifier = Modifier) {
    val blink by rememberInfiniteTransition(label = "cursor").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(530), RepeatMode.Reverse),
        label = "cursor-alpha",
    )
    val split = text.trimEnd().lastIndexOf(' ')
    val firm = if (split > 0) text.substring(0, split + 1) else ""
    val tail = if (split > 0) text.substring(split + 1) else text
    Text(
        text = buildAnnotatedString {
            append(firm)
            withStyle(SpanStyle(color = if (listening) NColors.g48 else NColors.g95)) { append(tail) }
            if (listening) withStyle(SpanStyle(color = NColors.rojo.copy(alpha = blink), fontWeight = FontWeight.Light)) { append("|") }
        },
        style = NTheme.typography.title.copy(fontSize = 26.sp, lineHeight = 32.sp),
        color = NColors.g95,
        textAlign = TextAlign.Center,
        maxLines = 2,
        modifier = modifier.fillMaxWidth(),
    )
}


/** Micro rojo 76 dp con halo de 10 dp (rojo al 18 %) mientras escucha; parado, disco `g20` para volver a empezar. */
@Composable
private fun MicButton(active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(if (active) NColors.rojo.copy(alpha = 0.18f) else NColors.g11, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(if (active) NColors.rojo else NColors.g20, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(NIcons.mic), contentDescription = null, tint = NColors.blanco, modifier = Modifier.size(32.dp))
        }
    }
}

private val SHEET_HEIGHT = 560.dp
/** Borde inferior del buscador de Buscar (20 arriba + 54 + 8): el velo empieza ahí y la barra se ve nítida. */
private val SEARCH_BAR_BOTTOM = 82.dp
private const val ROWS = 9
private const val COLS = 30
private val EXAMPLES = listOf(R.string.voice_example_home, R.string.voice_example_fuel, R.string.voice_example_pharmacy)

@Preview(name = "VoiceSheet — escuchando", widthDp = 412, heightDp = 916, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun VoiceSheetPreview() {
    NothingTheme {
        VoiceSheet(
            state = VoiceState.Listening("gasolinera suima", onDevice = true),
            level = 0.7f,
            onMicClick = {},
            onExample = {},
            onDismiss = {},
        )
    }
}
