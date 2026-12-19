package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.viz.DotWave
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/** Qué enseña la tarjeta de voz del coche. */
enum class CarVoicePhase { LISTENING, RESULTS, MESSAGE }

/**
 * Búsqueda por voz del coche con el estilo de la hoja «Escuchando» del móvil (boceto F10-B; petición del cliente,
 * 8-oct): sección («ESCUCHANDO»), lo que se va oyendo en grande con la última palabra en `g48` y el cursor rojo, la
 * onda de puntos ([DotWave]) y el micro rojo con halo («TOCA PARA PARAR»). Con resultados, lo oído de título y la lista
 * (la más indicada con su marcador en el acento); con un aviso (sin resultados, sin conexión), el texto y «Reintentar».
 */
@Composable
fun CarVoiceCard(
    phase: CarVoicePhase,
    section: String,
    text: String,
    level: Float,
    entries: List<CarListEntry.Item>,
    micLabel: String,
    retryLabel: String,
    onBack: () -> Unit,
    onMic: () -> Unit,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CAR_SEARCH_WIDTH,
    maxHeight: Dp = Dp.Unspecified,
    listState: LazyListState = rememberLazyListState(),
) {
    Column(
        modifier = modifier
            .width(width)
            .then(if (maxHeight != Dp.Unspecified) Modifier.heightIn(max = maxHeight) else Modifier)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card)
            .border(1.dp, NColors.g20, NShapes.card),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 6.dp),
        ) {
            NIconButton(icon = NIcons.atras, contentDescription = null, onClick = onBack, background = NColors.g11)
            Text(
                text = section.uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            if (phase != CarVoicePhase.LISTENING) {
                NIconButton(icon = NIcons.mic, contentDescription = null, onClick = onMic, size = 40.dp, background = NColors.g20)
            }
        }
        when (phase) {
            CarVoicePhase.LISTENING -> {
                Heard(text, listening = true, modifier = Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp))
                DotWave(level = level, cell = 7.dp, modifier = Modifier.padding(top = 14.dp))
                MicButton(onClick = onMic, modifier = Modifier.padding(top = 18.dp))
                Text(
                    text = micLabel.uppercase(),
                    style = NTheme.typography.section,
                    color = NColors.g57,
                    modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
                )
            }
            CarVoicePhase.RESULTS -> {
                Heard(text, listening = false, modifier = Modifier.padding(top = 2.dp, start = 24.dp, end = 24.dp, bottom = 6.dp))
                LazyColumn(state = listState, modifier = Modifier.padding(bottom = 8.dp)) {
                    items(entries, key = { it.key }) { CarListItemRow(it, onClick = { onPick(it.key) }) }
                }
            }
            CarVoicePhase.MESSAGE -> {
                Text(
                    text = text,
                    style = NTheme.typography.body,
                    color = NColors.g79,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp, start = 24.dp, end = 24.dp),
                )
                NButton(
                    text = retryLabel,
                    onClick = onMic,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
        }
    }
}

/** Lo oído: lo firme en `g95` y la última palabra (aún cambiando) en `g48` con el cursor rojo, como el móvil. */
@Composable
private fun Heard(text: String, listening: Boolean, modifier: Modifier = Modifier) {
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
        style = NTheme.typography.title.copy(fontSize = 24.sp, lineHeight = 30.sp),
        color = NColors.g95,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Micro rojo con halo (rojo al 18 %), 60 dp: tocarlo para de escuchar y busca lo oído. */
@Composable
private fun MicButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(NColors.rojo.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(NColors.rojo, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(NIcons.mic), contentDescription = null, tint = NColors.blanco, modifier = Modifier.size(26.dp))
        }
    }
}

@Preview(name = "CarVoiceCard — escuchando", widthDp = 440, heightDp = 380, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun CarVoiceCardPreview() {
    NothingTheme {
        CarVoiceCard(
            phase = CarVoicePhase.LISTENING,
            section = "Escuchando · es-ES",
            text = "gasolinera más cer",
            level = 0.6f,
            entries = emptyList(),
            micLabel = "Toca para parar",
            retryLabel = "Reintentar",
            onBack = {},
            onMic = {},
            onPick = {},
            modifier = Modifier.padding(10.dp),
        )
    }
}
