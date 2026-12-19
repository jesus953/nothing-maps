package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Velocímetro de navegación en coche/bici (brief §9.5/§9.6): disco 64 dp negro con borde 2 dp `g28`.
 * El número va en Space Grotesk 600 22sp —no en Doto, el brief se corrige a sí mismo en el mismo
 * párrafo— con «KM/H» debajo en `section` a 9sp. Si se supera el límite de la vía (`maxspeed` de OSM,
 * cuando esté en las teselas) el borde pasa a rojo.
 */
@Composable
fun Speedometer(
    speedKmh: Int,
    modifier: Modifier = Modifier,
    speedLimitKmh: Int? = null,
) {
    val overLimit = speedLimitKmh != null && speedKmh > speedLimitKmh
    val description = stringResource(R.string.cd_speedometer)
    Box(
        modifier = modifier
            .size(64.dp)
            .background(NColors.negro, CircleShape)
            .border(2.dp, if (overLimit) NColors.rojo else NColors.g28, CircleShape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "$speedKmh", style = NTheme.typography.num, color = NColors.g95)
            Text(
                text = stringResource(R.string.unit_kmh).uppercase(),
                style = NTheme.typography.section.copy(fontSize = 9.sp),
                color = NColors.g57,
            )
        }
    }
}

@Preview(name = "Speedometer — dentro de límite", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SpeedometerPreview() {
    NothingTheme { Speedometer(speedKmh = 38, speedLimitKmh = 50) }
}

@Preview(name = "Speedometer — supera el límite", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SpeedometerOverLimitPreview() {
    NothingTheme { Speedometer(speedKmh = 62, speedLimitKmh = 50) }
}
