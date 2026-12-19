package com.nothingmaps.core.ui.components.viz

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Muestra de 44×10 dp con **exactamente** el mismo trazo que el mapa (brief §5): se usa en las
 * pestañas de modo, en las hojas y en las listas de rutas guardadas. El dash reproduce
 * `generador/ui.py::line_sample` (grep), que es el trazo de referencia en dp — más fino que el de
 * la capa `line` del mapa (§6 #19), porque a este tamaño el trazo del mapa se vería como un bloque
 * sólido. No lleva halo negro: el componente de referencia (`ui.py`) tampoco lo pinta a esta
 * escala.
 *
 * Colores (§5): coche/pie rojo, bici amarillo; alternativa (`alt = true`, cualquier modo) `g36`.
 */
@Composable
fun RouteLineSample(
    mode: TravelMode,
    modifier: Modifier = Modifier,
    alt: Boolean = false,
    w: Dp = 44.dp,
    h: Dp = 10.dp,
) {
    val color = if (alt) NColors.g36 else if (mode == TravelMode.BICI) NColors.amarillo else NColors.rojo
    val description = stringResource(
        when {
            alt -> R.string.cd_route_sample_alt
            mode == TravelMode.COCHE -> R.string.cd_route_sample_coche
            mode == TravelMode.PIE -> R.string.cd_route_sample_pie
            else -> R.string.cd_route_sample_bici
        },
    )
    Canvas(
        modifier = modifier
            .size(w, h)
            .semantics { contentDescription = description },
    ) {
        val y = size.height / 2
        val start = Offset(if (mode == TravelMode.PIE) 3.5.dp.toPx() else 3.dp.toPx(), y)
        val end = Offset(size.width - 3.dp.toPx(), y)
        val (strokeWidth, pathEffect) = when (mode) {
            TravelMode.COCHE -> 5.dp.toPx() to null
            TravelMode.PIE -> 5.dp.toPx() to PathEffect.dashPathEffect(floatArrayOf(0f, 8.6.dp.toPx()), 0f)
            TravelMode.BICI -> 4.2.dp.toPx() to PathEffect.dashPathEffect(
                floatArrayOf(3.4.dp.toPx(), 7.2.dp.toPx()),
                0f,
            )
        }
        drawLine(
            color = color,
            start = start,
            end = end,
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = pathEffect,
        )
    }
}

@Preview(name = "RouteLineSample — coche", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun RouteLineSampleCochePreview() {
    NothingTheme { RouteLineSample(mode = TravelMode.COCHE) }
}

@Preview(name = "RouteLineSample — pie", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun RouteLineSamplePiePreview() {
    NothingTheme { RouteLineSample(mode = TravelMode.PIE) }
}

@Preview(name = "RouteLineSample — bici", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun RouteLineSampleBiciPreview() {
    NothingTheme { RouteLineSample(mode = TravelMode.BICI) }
}

@Preview(name = "RouteLineSample — alternativa", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun RouteLineSampleAltPreview() {
    NothingTheme { RouteLineSample(mode = TravelMode.COCHE, alt = true) }
}
