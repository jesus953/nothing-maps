package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta origen/destino (brief §7.5): 104 dp de alto, dos filas de 52. Fila 1: punto blanco
 * (10 dp en disco negro 18) + «Tu ubicación» + icono `mas` (tres puntos verticales: «más
 * opciones», el mismo icono y el mismo hueco que usa `generador/ui.py::od_card`, no un «+» de
 * añadir parada); línea de puntos vertical entre filas (2×6 dp de paso, `g48`). Fila 2: pin
 * pequeño 18×22 + destino + icono `intercambiar`. Separador `g28` entre filas con margen 32/44.
 */
@Composable
fun OriginDestinationCard(
    originLabel: String,
    destinationLabel: String,
    onOriginClick: () -> Unit,
    onDestinationClick: () -> Unit,
    onSwapClick: () -> Unit,
    modifier: Modifier = Modifier,
    onMoreClick: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(NShapes.card)
            .background(NColors.g11, NShapes.card),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clickable(onClick = onOriginClick)
                    .padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(18.dp).clip(CircleShape).background(NColors.negro, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(NColors.blanco, CircleShape))
                }
                Text(
                    text = originLabel,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                )
                Icon(
                    painter = painterResource(NIcons.mas),
                    contentDescription = stringResource(R.string.cd_more),
                    tint = NColors.g57,
                    modifier = Modifier.clickable(onClick = onMoreClick).size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .padding(start = 32.dp, end = 44.dp)
                    .height(1.dp)
                    .fillMaxWidth()
                    .background(NColors.g28),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clickable(onClick = onDestinationClick)
                    .padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(NIcons.pin),
                    contentDescription = null,
                    tint = NColors.rojo,
                    modifier = Modifier.size(width = 18.dp, height = 22.dp),
                )
                Text(
                    text = destinationLabel,
                    style = NTheme.typography.subtitle,
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                )
                Icon(
                    painter = painterResource(NIcons.intercambiar),
                    contentDescription = stringResource(R.string.cd_swap),
                    tint = NColors.g57,
                    modifier = Modifier.clickable(onClick = onSwapClick).size(20.dp),
                )
            }
        }
        // Línea de puntos entre filas (brief §7.5): centrada bajo el disco de origen, a caballo
        // entre las dos filas de 52 dp (coordenadas de `generador/ui.py::od_card`).
        DottedLine(
            color = NColors.g48,
            modifier = Modifier.offset(x = 23.dp, y = 40.dp).size(width = 2.dp, height = 26.dp),
        )
    }
}

/** Línea de puntos vertical (brief §7.5, §9.7): dot de 2 dp cada 6 dp de paso. */
@Composable
internal fun DottedLine(color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val x = size.width / 2
        drawLine(
            color = color,
            start = Offset(x, 1.dp.toPx()),
            end = Offset(x, size.height - 1.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0f, 6.dp.toPx()), 0f),
        )
    }
}

@Preview(name = "OriginDestinationCard", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun OriginDestinationCardPreview() {
    NothingTheme {
        OriginDestinationCard(
            originLabel = "Tu ubicación",
            destinationLabel = "Castillo del Cerro",
            onOriginClick = {},
            onDestinationClick = {},
            onSwapClick = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
