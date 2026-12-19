package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Chip contorno (`NTag`, brief §7.5): altura 22, radio 6, borde `g28`, texto `g79` Space Mono
 * 11sp MAYÚSC, con icono 12–13 dp opcional. Mayúsculas con `.uppercase()`, nunca en el string.
 */
@Composable
fun NTag(text: String, modifier: Modifier = Modifier, icon: Int? = null) {
    Row(
        modifier = modifier
            .height(22.dp)
            .wrapContentWidth()
            .clip(NShapes.chip)
            .border(1.dp, NColors.g28, NShapes.chip)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = NColors.g79,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text.uppercase(),
            style = NTheme.typography.monoSmall.copy(fontSize = 11.sp, letterSpacing = 0.03f.em),
            color = NColors.g79,
        )
    }
}

@Preview(name = "NTag — sin icono", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NTagPreview() {
    NothingTheme { NTag(text = "Sendero") }
}

@Preview(name = "NTag — con icono", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NTagIconPreview() {
    NothingTheme { NTag(text = "Escaleras", icon = NIcons.escaleras) }
}
