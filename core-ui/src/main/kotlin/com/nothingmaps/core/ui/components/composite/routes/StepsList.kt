package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.components.viz.maneuverStringRes
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.StepUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Lista de indicaciones (brief §9.7, `09_pasos`): disco 40 dp `g11` con icono UI 20 dp por
 * maniobra (la llegada usa `bandera` en rojo), línea de puntos vertical entre discos (2×6 dp,
 * `g36`), texto 14.5sp y distancia del tramo en `mono-small` `g57`. Separación 52 dp.
 */
@Composable
fun StepsList(steps: List<StepUi>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            StepRow(step = step, showConnector = index < steps.lastIndex)
        }
    }
}

@Composable
fun StepRow(step: StepUi, modifier: Modifier = Modifier, showConnector: Boolean = true) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 16.dp),
    ) {
        if (showConnector) {
            DottedLine(
                color = NColors.g36,
                modifier = Modifier.offset(x = 19.dp, y = 40.dp).size(width = 2.dp, height = 20.dp),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val arrival = step.kind == ManeuverKind.LLEGADA
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(NColors.g11, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(NIcons.maneuver(step.kind)),
                    contentDescription = stringResource(maneuverStringRes(step.kind)),
                    tint = if (arrival) NColors.rojo else NColors.g95,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = step.text,
                style = NTheme.typography.body.copy(fontSize = 14.5.sp),
                color = NColors.g95,
                modifier = Modifier.weight(1f).padding(start = 14.dp),
            )
            Text(
                text = step.distanceLabel.uppercase(),
                style = NTheme.typography.monoSmall,
                color = NColors.g57,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Preview(name = "StepsList", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun StepsListPreview() {
    NothingTheme {
        StepsList(
            steps = listOf(
                StepUi(ManeuverKind.RECTO, "Sal por Calle Real", "60 m"),
                StepUi(ManeuverKind.IZQUIERDA, "Gira a la izquierda por Calle Cantarranas", "120 m"),
                StepUi(ManeuverKind.ROTONDA, "En la rotonda, toma la 2.ª salida hacia Cuesta del Castillo", "300 m"),
                StepUi(ManeuverKind.LLEGADA, "Has llegado", "0 m"),
            ),
        )
    }
}
