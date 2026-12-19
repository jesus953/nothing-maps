package com.nothingmaps.core.ui.components.viz

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Perfil de altimetría en matriz de puntos (brief §7.6): 47 columnas × 7 filas en 376×64 dp por
 * defecto; la variante compacta de navegación en bici (§9.6) es 376×32 con 5 filas
 * (`rows = 5, height = 32.dp`). Puntos encendidos en `g79` desde abajo según [litDots]; el resto en
 * `g25` a mitad de radio del punto encendido (el brief no fija un radio absoluto para `DotBar`,
 * solo esta proporción relativa entre encendido/apagado, igual que en [DotMatrixManeuver]).
 *
 * `traveledUpTo` (navegación bici, §9.6): las columnas antes de este índice se pintan en amarillo
 * (recorrido) y la columna en este índice en blanco (actual); el resto sigue en `g79`. `null` en
 * el planificador, donde no hay recorrido.
 */
@Composable
fun DotBar(
    heights: List<Float>,
    modifier: Modifier = Modifier,
    rows: Int = 7,
    width: Dp = 376.dp,
    height: Dp = 64.dp,
    traveledUpTo: Int? = null,
) {
    val description = stringResource(R.string.cd_altimetry)
    Canvas(
        modifier = modifier
            .size(width, height)
            .semantics { contentDescription = description },
    ) {
        if (heights.isEmpty()) return@Canvas
        val hmin = heights.min()
        val hmax = heights.max()
        val cols = heights.size
        val cellW = size.width / cols
        val cellH = size.height / rows
        val litRadius = min(cellW, cellH) * 0.4f
        val dimRadius = litRadius / 2f
        heights.forEachIndexed { col, h ->
            val lit = litDots(h, hmin, hmax, rows)
            val color = when {
                traveledUpTo == null -> NColors.g79
                col < traveledUpTo -> NColors.amarillo
                col == traveledUpTo -> NColors.blanco
                else -> NColors.g79
            }
            for (row in 0 until rows) {
                val rowFromBottom = rows - 1 - row
                val center = Offset((col + 0.5f) * cellW, (row + 0.5f) * cellH)
                if (rowFromBottom < lit) {
                    drawCircle(color = color, radius = litRadius, center = center)
                } else {
                    drawCircle(color = NColors.g25, radius = dimRadius, center = center)
                }
            }
        }
    }
}

/**
 * `litDots(h, hmin, hmax) = 1 + round((h−hmin)/(hmax−hmin)×6)` (brief §7.6), generalizado a
 * `rows` filas (`rows − 1` en vez de 6 fijo: con `rows = 7` da exactamente la fórmula del brief).
 * Si `hmax == hmin` (perfil llano) devuelve 1 para no dividir por cero.
 */
fun litDots(h: Float, hmin: Float, hmax: Float, rows: Int = 7): Int {
    if (hmax <= hmin) return 1
    val raw = 1 + ((h - hmin) / (hmax - hmin) * (rows - 1)).roundToInt()
    return raw.coerceIn(1, rows)
}

@Preview(name = "DotBar — 47×7", widthDp = 400, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun DotBarPreview() {
    val heights = List(47) { i -> 40f + 30f * kotlin.math.sin(i / 6f) + i * 1.6f }
    NothingTheme { DotBar(heights = heights) }
}

@Preview(name = "DotBar — compacto 5 filas, recorrido", widthDp = 400, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun DotBarCompactPreview() {
    val heights = List(47) { i -> 40f + 30f * kotlin.math.sin(i / 6f) + i * 1.6f }
    NothingTheme { DotBar(heights = heights, rows = 5, height = 32.dp, traveledUpTo = 18) }
}
