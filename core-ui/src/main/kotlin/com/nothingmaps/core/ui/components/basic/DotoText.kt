package com.nothingmaps.core.ui.components.basic

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Texto en Doto (brief §4): la matriz de puntos se reserva a los TRES datos «héroe» del brief.
 * No la uses para nada más; para el resto de números usa `Text` con `NTheme.typography.numBig`,
 * `.num` o `.monoNum`.
 */
enum class DotoRole {
    /** 56sp. Minutos de la ruta en la hoja del planificador (04–06). */
    DISPLAY,

    /** 52sp. Distancia a la maniobra en la tarjeta de navegación (07–08). */
    BIG,

    /** 36sp. Hora de llegada en navegación. */
    MID,
}

@Composable
fun DotoText(
    text: String,
    role: DotoRole,
    modifier: Modifier = Modifier,
    color: Color = NColors.g95,
) {
    val style: TextStyle = when (role) {
        DotoRole.DISPLAY -> NTheme.typography.displayDot
        DotoRole.BIG -> NTheme.typography.bigDot
        DotoRole.MID -> NTheme.typography.midDot
    }
    Text(text = text, style = style, color = color, modifier = modifier)
}

@Preview(name = "DotoText — display (minutos)", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun DotoTextDisplayPreview() {
    NothingTheme { DotoText("24", DotoRole.DISPLAY) }
}

@Preview(name = "DotoText — big (distancia a maniobra)", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun DotoTextBigPreview() {
    NothingTheme { DotoText("130", DotoRole.BIG) }
}

@Preview(name = "DotoText — mid (hora de llegada)", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun DotoTextMidPreview() {
    NothingTheme { DotoText("10:27", DotoRole.MID) }
}
