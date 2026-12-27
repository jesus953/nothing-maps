package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Chapa de una línea de transporte («U6», «62», «REX 2522»): el nombre en texto sobre el color que publica
 * la empresa. Sin color → chapa de contorno gris. Nunca logos de terceros.
 *
 * El texto sale en blanco o en negro según lo claro que sea el fondo; el color de texto de la empresa solo
 * se respeta si contrasta de verdad (hay feeds con texto negro sobre azul oscuro).
 */
@Composable
fun NLineBadge(
    name: String,
    modifier: Modifier = Modifier,
    colorArgb: Int? = null,
    textColorArgb: Int? = null,
) {
    val fill = colorArgb?.let { Color(it).copy(alpha = 1f) }
    val text = lineBadgeTextColor(fill, textColorArgb?.let { Color(it).copy(alpha = 1f) })
    Box(
        modifier = modifier
            .height(22.dp)
            .defaultMinSize(minWidth = 28.dp)
            .clip(NShapes.chip)
            .then(
                if (fill != null) Modifier.background(fill)
                else Modifier.border(1.dp, NColors.g28, NShapes.chip),
            )
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name,
            style = NTheme.typography.monoSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            color = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Color del texto de la chapa: el de la empresa si contrasta (≥ 3:1), si no blanco o negro. */
internal fun lineBadgeTextColor(fill: Color?, wanted: Color?): Color {
    if (fill == null) return NColors.g95
    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }
    if (wanted != null && contrast(fill, wanted) >= 3f) return wanted
    return if (contrast(fill, Color.White) >= contrast(fill, Color.Black)) Color.White else Color.Black
}

@Preview(name = "NLineBadge", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NLineBadgePreview() {
    NothingTheme { NLineBadge(name = "U6", colorArgb = 0xFF9D6830.toInt()) }
}

@Preview(name = "NLineBadge — sin color", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NLineBadgePlainPreview() {
    NothingTheme { NLineBadge(name = "REX 2522") }
}
