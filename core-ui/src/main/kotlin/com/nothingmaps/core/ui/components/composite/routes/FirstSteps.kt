package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.viz.maneuverStringRes
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.StepUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * «PRIMEROS PASOS» de la ruta a pie (brief §9.4): cabecera de sección + las 2 primeras maniobras,
 * icono UI 20 dp `g79` (no en disco, a diferencia de [StepRow]/`09_pasos`), texto 14sp truncado,
 * distancia `mono-small`.
 */
@Composable
fun FirstSteps(steps: List<StepUi>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        NSectionHeader(title = stringResource(R.string.section_primeros_pasos))
        steps.forEach { step ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(NIcons.maneuver(step.kind)),
                    contentDescription = stringResource(maneuverStringRes(step.kind)),
                    tint = NColors.g79,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = step.text,
                    style = NTheme.typography.body.copy(fontSize = 14.sp),
                    color = NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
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
}

@Preview(name = "FirstSteps", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun FirstStepsPreview() {
    NothingTheme {
        FirstSteps(
            steps = listOf(
                StepUi(ManeuverKind.RECTO, "Continúa recto por Calle Cantarranas", "120 m"),
                StepUi(ManeuverKind.IZQUIERDA, "Gira a la izquierda por Cuesta del Castillo", "80 m"),
            ),
        )
    }
}
