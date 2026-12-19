package com.nothingmaps.core.ui.components.viz

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Onda en matriz de puntos (boceto F10-B): 30 columnas × 9 filas de 9 dp que se mueven a cada fotograma. El nivel de
 * voz (0..1, llega a ≈ 10 Hz) se suaviza y modula una envolvente más alta en el centro con dos ondas que corren en
 * sentidos opuestos; cada columna enciende desde el centro 1, 3, 5, 7 o 9 puntos, en `g95` y en rojo desde 7; el resto
 * en `g16`. En silencio queda la línea central de puntos.
 * Compartida por la hoja de voz del móvil y la del coche; [cell] = tamaño de cada punto.
 */
@Composable
fun DotWave(level: Float, modifier: Modifier = Modifier, cell: Dp = 9.dp) {
    var time by remember { mutableFloatStateOf(0f) }
    var smooth by remember { mutableFloatStateOf(0f) }
    val target by rememberUpdatedState(level)
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameMillis { now ->
                val dt = if (last == 0L) 16f else (now - last).coerceIn(1L, 100L).toFloat()
                last = now
                time += dt / 1000f
                // Sube rápido y baja algo más despacio, como un vúmetro.
                val k = if (target > smooth) 0.35f else 0.12f
                smooth += (target - smooth) * k
            }
        }
    }
    Canvas(modifier = modifier.size(width = cell * COLS, height = cell * ROWS)) {
        val cell = cell.toPx()
        val r = cell * 0.34f
        for (x in 0 until COLS) {
            val envelope = 0.35f + 0.65f * sin(PI.toFloat() * x / (COLS - 1))
            val ripple = 0.55f + 0.45f * sin(x * 0.9f - time * 9f) * cos(x * 0.37f + time * 5.3f)
            val value = (smooth * 1.25f * envelope * ripple).coerceIn(0f, 1f)
            val lit = 1 + 2 * (value * 4.99f).toInt()
            for (y in 0 until ROWS) {
                val on = abs(y - ROWS / 2) <= lit / 2
                val color = when {
                    !on -> NColors.g16
                    lit >= 7 -> NColors.rojo
                    else -> NColors.g95
                }
                drawCircle(color = color, radius = r, center = Offset(x * cell + cell / 2, y * cell + cell / 2))
            }
        }
    }
}

private const val ROWS = 9
private const val COLS = 30
