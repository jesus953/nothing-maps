package com.nothingmaps.core.ui.components.viz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.icons.DotPatterns
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Retraso entre la aparición de cada columna al cambiar de maniobra (brief §7.6). */
private const val COLUMN_STAGGER_MS = 80L
private const val GRID = 9

/**
 * Matriz de puntos 9×9 de una maniobra (brief §7.6, los `.txt` de `iconos/dot` vía [DotPatterns]). Punto
 * encendido: radio `celda×0.41` en `g95`; apagado: radio `celda×0.185` en `g25` (siempre se pinta,
 * es lo que da el aspecto Glyph). 68 dp en la tarjeta de navegación, 48 en listas (pásalo en
 * [size]).
 *
 * `loading = true` pinta el bucle de «Recalculando…» (§9.5): el brief no define un patrón propio
 * para este estado (solo los 8 de [ManeuverKind]), así que se anima un barrido continuo
 * columna-a-columna sobre el patrón vigente, reutilizando únicamente los dos estados de punto ya
 * definidos (encendido/apagado) en vez de inventar un icono nuevo.
 */
@Composable
fun DotMatrixManeuver(
    kind: ManeuverKind,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    loading: Boolean = false,
) {
    val pattern = DotPatterns.of(kind)
    val columnAppear = remember { List(GRID) { Animatable(0f) } }
    LaunchedEffect(kind, loading) {
        if (!loading) {
            columnAppear.forEachIndexed { col, anim ->
                launch {
                    anim.snapTo(0f)
                    delay(col * COLUMN_STAGGER_MS)
                    anim.animateTo(1f, tween(120))
                }
            }
        } else {
            columnAppear.forEach { it.snapTo(1f) }
        }
    }
    // La transición infinita solo se crea cuando hace falta (`loading`): una `rememberInfiniteTransition`
    // viva de por vida en TODAS las instancias (también las estáticas de una lista) nunca llega a
    // «idle» y cuelga la sincronización de los tests de Compose (Roborazzi incluido).
    val loopPhase = if (loading) rememberLoopPhase() else 0f
    val description = stringResource(maneuverStringRes(kind))
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = description },
    ) {
        val cell = this.size.width / GRID
        for (row in 0 until GRID) {
            for (col in 0 until GRID) {
                val center = Offset((col + 0.5f) * cell, (row + 0.5f) * cell)
                drawDot(center, cell * 0.185f, NColors.g25)
                val on = pattern[row][col]
                if (on) {
                    val alpha = if (loading) {
                        // Barrido: la columna se enciende al paso de `loopPhase`.
                        (1f - (kotlin.math.abs(loopPhase - col) / GRID)).coerceIn(0f, 1f)
                    } else {
                        columnAppear[col].value
                    }
                    if (alpha > 0f) {
                        drawDot(center, cell * 0.41f, NColors.g95.copy(alpha = alpha))
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawDot(center: Offset, radius: Float, color: androidx.compose.ui.graphics.Color) {
    drawCircle(color = color, radius = radius, center = center)
}

@Composable
private fun rememberLoopPhase(): Float {
    val infinite = rememberInfiniteTransition(label = "dot-matrix-loop")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = GRID.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((GRID * COLUMN_STAGGER_MS * 3).toInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "dot-matrix-loop-phase",
    )
    return phase
}

/** Visible en el módulo: la reutiliza [com.nothingmaps.core.ui.components.composite.routes.StepRow]. */
internal fun maneuverStringRes(kind: ManeuverKind): Int = when (kind) {
    ManeuverKind.RECTO -> com.nothingmaps.core.ui.R.string.man_recto
    ManeuverKind.DERECHA -> com.nothingmaps.core.ui.R.string.man_derecha
    ManeuverKind.IZQUIERDA -> com.nothingmaps.core.ui.R.string.man_izquierda
    ManeuverKind.LEVE_DERECHA -> com.nothingmaps.core.ui.R.string.man_leve_derecha
    ManeuverKind.LEVE_IZQUIERDA -> com.nothingmaps.core.ui.R.string.man_leve_izquierda
    ManeuverKind.CAMBIO_SENTIDO -> com.nothingmaps.core.ui.R.string.man_cambio_sentido
    ManeuverKind.ROTONDA -> com.nothingmaps.core.ui.R.string.man_rotonda
    ManeuverKind.LLEGADA -> com.nothingmaps.core.ui.R.string.man_llegada
}

@Preview(name = "DotMatrixManeuver — recto 68dp", showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun DotMatrixManeuverRectoPreview() {
    NothingTheme { DotMatrixManeuver(kind = ManeuverKind.RECTO) }
}

@Preview(name = "DotMatrixManeuver — rotonda 48dp", showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun DotMatrixManeuverRotondaPreview() {
    NothingTheme { DotMatrixManeuver(kind = ManeuverKind.ROTONDA, size = 48.dp) }
}

@Preview(name = "DotMatrixManeuver — recalculando", showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun DotMatrixManeuverLoadingPreview() {
    NothingTheme { DotMatrixManeuver(kind = ManeuverKind.RECTO, loading = true) }
}
