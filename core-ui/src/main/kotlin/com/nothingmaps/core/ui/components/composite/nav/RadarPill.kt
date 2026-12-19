package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Píldora de radar (boceto F10-A, `docs/bocetos/radares-voz.png`): ocupa el sitio de la [WarningPill] bajo la tarjeta de
 * maniobra. Fondo negro, borde `g28` (rojo si vas por encima del límite), icono `radar` amarillo 17 dp y el texto en
 * `mono` MAYÚSCULAS («RADAR 80 · 450 M», «TRAMO · MEDIA 78 / 80 · 2,1 KM», «SEMÁFORO · 300 M»).
 */
@Composable
fun RadarPill(text: String, overLimit: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(36.dp)
            .wrapContentWidth()
            .clip(NShapes.pill)
            .background(NColors.negro, NShapes.pill)
            .border(1.dp, if (overLimit) NColors.rojo else NColors.g28, NShapes.pill)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painter = painterResource(NIcons.radar), contentDescription = null, tint = NColors.amarillo, modifier = Modifier.size(17.dp))
        Text(text = text.uppercase(), style = NTheme.typography.mono.copy(fontSize = 13.sp, letterSpacing = 0.04.sp), color = NColors.g95)
    }
}

/**
 * Señal de límite de velocidad junto al velocímetro (boceto F10-A): disco blanco de 42 dp con aro rojo de 4 dp y el
 * número en negro (Space Grotesk 600). Es la señal de tráfico, por eso usa `blanco` (§3.1: «texto sobre rojo», pin).
 */
@Composable
fun SpeedLimitSign(limitKmh: Int, modifier: Modifier = Modifier, size: Int = 42) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(NColors.blanco, CircleShape)
            .border((size / 10.5f).dp, NColors.rojo, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$limitKmh",
            style = NTheme.typography.body.copy(fontSize = (size * 0.4f).sp, fontWeight = FontWeight.SemiBold),
            color = NColors.negro,
        )
    }
}

@Preview(name = "RadarPill", showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun RadarPillPreview() {
    NothingTheme { RadarPill(text = "Radar 80 · 450 m", overLimit = true) }
}

@Preview(name = "SpeedLimitSign", showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun SpeedLimitSignPreview() {
    NothingTheme { SpeedLimitSign(limitKmh = 80) }
}
