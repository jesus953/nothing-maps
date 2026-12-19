package com.nothingmaps.core.ui.components.composite

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

// Entrada animada (petición de cliente, T7.3): letra a letra, ~160 ms de fundido por carácter,
// escalonadas ~18 ms. Subtítulo/distancia con un fundido simple detrás.
private const val CHAR_FADE_MS = 160
private const val CHAR_STAGGER_MS = 18

/**
 * Fila de sugerencia de búsqueda (brief §9.2): 64 dp, icono en disco 40 dp `g11`, título 16sp con
 * la parte que **coincide** con la búsqueda en `g95`/600 y el resto en `g79` (vía `matchRanges`,
 * los `IntRange` de `SuggestionUi.match` del VM, fuera de este encargo), subtítulo 13.5 `g57`,
 * distancia a la derecha en `mono-small` `g57`. Separador con margen izq. 72 (el disco 40 + 2×16
 * de padding lateral: lo añade quien liste las filas, con [com.nothingmaps.core.ui.components.basic.NDivider]).
 *
 * [animateEntrance] anima el título letra a letra (con fundido) y luego subtítulo/distancia: solo
 * lo pone a `true` quien liste las filas para un resultado que ACABA de entrar con un `placeId`
 * nuevo (una fila que solo cambia de posición ya se recoloca con `Modifier.animateItem`, sin
 * volver a animarse).
 */
@Composable
fun SuggestionRow(
    icon: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    matchRanges: List<IntRange> = emptyList(),
    iconTint: Color = NColors.g95,
    subtitle: String? = null,
    distance: String? = null,
    animateEntrance: Boolean = false,
) {
    val anim = rememberSuggestionEntrance(title, matchRanges, animateEntrance)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(NColors.g11, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(icon), contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                text = anim.title,
                style = NTheme.typography.body.copy(fontSize = 16.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = NTheme.typography.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(anim.metaAlpha),
                )
            }
        }
        if (distance != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = distance.uppercase(),
                style = NTheme.typography.monoSmall,
                color = NColors.g57,
                modifier = Modifier.alpha(anim.metaAlpha),
            )
        }
    }
}

private class SuggestionEntranceState(val title: AnnotatedString, val metaAlpha: Float)

/**
 * Sin animar: mismo resultado de siempre (color por `matchRanges`, alpha 1). Animando: cada
 * carácter lleva su propio `SpanStyle` con el alpha que le toca según cuánto ha avanzado
 * `reveal` (un solo `Animatable` para todo el título, no uno por letra); el redibujado es por
 * recomposición de esta fila en concreto, no de la lista — el resto de filas no leen este estado.
 */
@Composable
private fun rememberSuggestionEntrance(title: String, matchRanges: List<IntRange>, animate: Boolean): SuggestionEntranceState {
    val totalTitleMs = remember(title) { (title.length - 1).coerceAtLeast(0) * CHAR_STAGGER_MS + CHAR_FADE_MS }
    val reveal = remember(title, animate) { Animatable(if (animate) 0f else totalTitleMs.toFloat()) }
    val metaAlpha = remember(title, animate) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(title, animate) {
        if (animate) {
            reveal.animateTo(totalTitleMs.toFloat(), tween(durationMillis = totalTitleMs, easing = LinearEasing))
            metaAlpha.animateTo(1f, tween(durationMillis = CHAR_FADE_MS))
        }
    }
    val revealMs = reveal.value
    val titleText = buildAnnotatedString {
        title.forEachIndexed { index, ch ->
            val matched = matchRanges.any { index in it }
            val baseColor = if (matched) NColors.g95 else NColors.g79
            val charAlpha = if (animate) {
                ((revealMs - index * CHAR_STAGGER_MS) / CHAR_FADE_MS).coerceIn(0f, 1f)
            } else {
                1f
            }
            withStyle(SpanStyle(color = baseColor.copy(alpha = charAlpha), fontWeight = if (matched) FontWeight.SemiBold else FontWeight.Normal)) {
                append(ch)
            }
        }
    }
    return SuggestionEntranceState(titleText, metaAlpha.value)
}

@Preview(name = "SuggestionRow — lugar guardado", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SuggestionRowSavedPreview() {
    NothingTheme {
        SuggestionRow(
            icon = NIcons.estrellaLlena,
            iconTint = NColors.amarillo,
            title = "Castillo del Cerro",
            matchRanges = listOf(0..7),
            subtitle = "Monumento · Cerro Alto",
            distance = "1,2 km",
            onClick = {},
        )
    }
}

@Preview(name = "SuggestionRow — restaurante", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SuggestionRowPlacePreview() {
    NothingTheme {
        SuggestionRow(
            icon = NIcons.poi(com.nothingmaps.core.model.PoiCategory.RESTAURANTE),
            title = "Restaurante El Mirador",
            matchRanges = listOf(0..10),
            subtitle = "Restaurante · Abierto hasta las 23:30",
            onClick = {},
        )
    }
}
