package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.ManeuverKind

/**
 * Tarjetas de navegación de la skin Minimapa, calcadas del CSS del prototipo (`docs/skins/fuente/minimapa/template.html`):
 * maniobra (`#man`) y «luego» (`#next`) arriba a la izquierda, llegada (`#eta`) abajo a la izquierda. Las medidas del
 * prototipo son píxeles lógicos de una pantalla de 1196 de ancho útil; [scale] las lleva a la del coche.
 * No llevan nada que se pueda tocar: salir y silenciar van en la tira de acciones de Android Auto.
 */
@Composable
fun MinimapNavHud(
    kind: ManeuverKind,
    distanceText: String,
    streetName: String?,
    nextKind: ManeuverKind?,
    nextStreetName: String?,
    nextLabel: String,
    arrivalTime: String,
    arrivalLabel: String,
    minutes: String,
    minutesLabel: String,
    km: String,
    kmLabel: String,
    routeColor: Color,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    fun px(v: Float): Dp = (v * scale).dp
    fun font(v: Float) = (v * scale).sp
    Box(modifier = modifier.fillMaxSize().padding(px(26f))) {
        Column(modifier = Modifier.align(Alignment.TopStart)) {
            // #man: 330 de ancho, barra izquierda de 6 del color de la ruta, icono de 52.
            Row(
                modifier = Modifier
                    .width(px(330f))
                    .shadow(px(14f), RoundedCornerShape(px(20f)), clip = false, ambientColor = CardShadow, spotColor = CardShadow)
                    .clip(RoundedCornerShape(px(20f)))
                    .background(CardBg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 16 de relleno arriba y abajo + el bloque de texto (34 + 4 + 23) = 93 de alto.
                Row(modifier = Modifier.height(px(93f)), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.width(px(6f)).height(px(93f)).background(routeColor))
                    Spacer(Modifier.width(px(18f)))
                    ManeuverGlyph(kind, px(52f), Color.White)
                    Spacer(Modifier.width(px(16f)))
                    Column(modifier = Modifier.padding(end = px(20f))) {
                        Text(
                            text = distanceText.ifEmpty { "—" },
                            style = TextStyle(
                                color = Color.White, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
                                fontSize = font(34f), lineHeight = font(34f), letterSpacing = font(-0.5f),
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = streetName.orEmpty(),
                            style = TextStyle(
                                color = Color.White.copy(alpha = 0.9f), fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Medium, fontSize = font(19f), lineHeight = font(23f),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = px(4f)).widthIn(max = px(230f)),
                        )
                    }
                }
            }
            if (nextKind != null) {
                Spacer(Modifier.height(px(13f)))
                // #next: píldora de radio 14 con el icono pequeño y «Luego … · calle».
                Row(
                    modifier = Modifier
                        .shadow(px(10f), RoundedCornerShape(px(14f)), clip = false, ambientColor = CardShadow, spotColor = CardShadow)
                        .clip(RoundedCornerShape(px(14f)))
                        .background(CardBg)
                        .padding(horizontal = px(14f), vertical = px(8f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(px(8f)),
                ) {
                    ManeuverGlyph(nextKind, px(20f), Color.White)
                    Text(
                        text = if (nextStreetName.isNullOrBlank()) nextLabel else "$nextLabel · $nextStreetName",
                        style = TextStyle(
                            color = Color.White, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium,
                            fontSize = font(15f), lineHeight = font(19f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = px(300f)),
                    )
                }
            }
        }
        // #eta: llegada, minutos y kilómetros.
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .shadow(px(14f), RoundedCornerShape(px(20f)), clip = false, ambientColor = CardShadow, spotColor = CardShadow)
                .clip(RoundedCornerShape(px(20f)))
                .background(CardBg)
                .padding(horizontal = px(22f), vertical = px(12f)),
            horizontalArrangement = Arrangement.spacedBy(px(24f)),
        ) {
            EtaCell(arrivalTime, arrivalLabel, scale)
            EtaCell(minutes, minutesLabel, scale)
            EtaCell(km, kmLabel, scale)
        }
    }
}

@Composable
private fun EtaCell(value: String, label: String, scale: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = TextStyle(
                color = Color.White, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
                fontSize = (22f * scale).sp, lineHeight = (24f * scale).sp,
            ),
            maxLines = 1,
        )
        Text(
            text = label,
            style = TextStyle(
                color = Color.White.copy(alpha = 0.7f), fontFamily = FontFamily.SansSerif,
                fontSize = (13f * scale).sp, lineHeight = (14f * scale).sp,
            ),
            maxLines = 1,
        )
    }
}

/**
 * Icono de maniobra con el trazo del prototipo (lienzo de 48, línea de 5 con extremos redondos). Derecha, izquierda y
 * llegada son sus mismos `path`; el resto sigue ese estilo.
 */
@Composable
private fun ManeuverGlyph(kind: ManeuverKind, size: Dp, color: Color) {
    val spec = remember(kind) { glyphOf(kind) }
    Canvas(modifier = Modifier.size(size)) {
        val k = this.size.width / 48f
        scale(k, k, pivot = Offset.Zero) {
            if (spec.mirror) {
                scale(-1f, 1f, pivot = Offset(24f, 24f)) { drawGlyph(spec, color) }
            } else {
                drawGlyph(spec, color)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlyph(spec: Glyph, color: Color) {
    for (p in spec.strokes) drawPath(p, color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    for (p in spec.fills) drawPath(p, color)
    spec.hole?.let { drawCircle(MinimapHudColors.glyphHole, radius = it.third, center = Offset(it.first, it.second)) }
}

private class Glyph(
    val strokes: List<Path>,
    val fills: List<Path> = emptyList(),
    val mirror: Boolean = false,
    val hole: Triple<Float, Float, Float>? = null,
)

private fun path(d: String): Path = PathParser().parsePathString(d).toPath()

private fun glyphOf(kind: ManeuverKind): Glyph {
    val turn = listOf(path("M14 42V24a6 6 0 0 1 6-6h16"), path("M29 10l8 8-8 8"))
    val slight = listOf(path("M18 42V30L32 16"), path("M21 14h13v13"))
    return when (kind) {
        ManeuverKind.DERECHA -> Glyph(turn)
        ManeuverKind.IZQUIERDA -> Glyph(turn, mirror = true)
        ManeuverKind.LEVE_DERECHA -> Glyph(slight)
        ManeuverKind.LEVE_IZQUIERDA -> Glyph(slight, mirror = true)
        ManeuverKind.RECTO -> Glyph(listOf(path("M24 42V10"), path("M15 19l9-9 9 9")))
        ManeuverKind.CAMBIO_SENTIDO -> Glyph(listOf(path("M32 42V20a8 8 0 0 0-16 0v10"), path("M8 23l8 8 8-8")))
        ManeuverKind.ROTONDA -> Glyph(listOf(path("M24 42V32"), path("M24 32a8 8 0 1 1 8-8"), path("M32 24V10"), path("M26 16l6-6 6 6")))
        ManeuverKind.LLEGADA -> Glyph(
            strokes = emptyList(),
            fills = listOf(path("M24 4a13 13 0 0 0-13 13c0 10 13 26 13 26s13-16 13-26A13 13 0 0 0 24 4z")),
            hole = Triple(24f, 17f, 5f),
        )
    }
}

/** `.card` del prototipo: rgba(20,20,26,.86). (El desenfoque de fondo del CSS no existe sobre una superficie de vídeo.) */
private val CardBg = MinimapHudColors.cardBg
private val CardShadow = MinimapHudColors.cardShadow
