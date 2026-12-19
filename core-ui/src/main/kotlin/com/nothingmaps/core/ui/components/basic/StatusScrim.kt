package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Degradado de la barra de estado sobre el mapa a sangre (brief §7.1): `#000000e0 →
 * transparente`, 120 dp de alto, para que la hora/batería del sistema se lean sin una barra
 * opaca. En pantallas de lista no se usa: ahí la barra de estado es `#000` sólido (lo resuelve la
 * pantalla, no este componente).
 */
@Composable
fun StatusScrim(modifier: Modifier = Modifier) {
    val brush = Brush.verticalGradient(
        colors = listOf(Color.Black.copy(alpha = 0.878f), Color.Transparent),
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp)
            .background(brush),
    )
}

@Preview(name = "StatusScrim", widthDp = 380, heightDp = 160, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun StatusScrimPreview() {
    NothingTheme { StatusScrim() }
}
