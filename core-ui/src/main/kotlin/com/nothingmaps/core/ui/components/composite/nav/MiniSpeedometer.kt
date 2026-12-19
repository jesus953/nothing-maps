package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

private val MiniSpeedShape = RoundedCornerShape(13.dp) // radio = alto / 2

/**
 * Velocímetro mínimo (pedido del cliente) para bici, a pie y la grabación libre: píldora de 26 dp de alto (≥ 48 de
 * ancho) negra con borde 1 dp `g20`; número en Space Grotesk 600 15sp `g95` y «KM/H» en Space Mono 9sp `g57`. Sin
 * Doto (§4: no es dato héroe) ni sombra. En coche sigue el [Speedometer] grande de §9.5.
 */
@Composable
fun MiniSpeedometer(speedKmh: Int, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.cd_mini_speedometer, speedKmh)
    Row(
        modifier = modifier
            .height(26.dp)
            .widthIn(min = 48.dp)
            .background(NColors.negro, MiniSpeedShape)
            .border(1.dp, NColors.g20, MiniSpeedShape)
            .padding(horizontal = 9.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        Text(
            text = "$speedKmh",
            style = NTheme.typography.num.copy(fontSize = 15.sp, lineHeight = 15.sp),
            color = NColors.g95,
        )
        Text(
            text = stringResource(R.string.unit_kmh).uppercase(),
            style = NTheme.typography.mono.copy(fontSize = 9.sp, lineHeight = 9.sp, letterSpacing = 0.sp),
            color = NColors.g57,
        )
    }
}

@Preview(name = "MiniSpeedometer", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun MiniSpeedometerPreview() {
    NothingTheme { MiniSpeedometer(speedKmh = 18) }
}

@Preview(name = "MiniSpeedometer — tres cifras", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun MiniSpeedometerWidePreview() {
    NothingTheme { MiniSpeedometer(speedKmh = 104) }
}
