package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Chip relleno (brief §7.5, la «12 MP» de la referencia): altura 22–23 dp, radio 6, fondo `g57`,
 * texto negro Space Mono 11.5sp MAYÚSCULAS. El texto se pasa tal cual y se pone en mayúsculas
 * aquí con `.uppercase()`, nunca en el string de origen (§0/§4).
 */
@Composable
fun NChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(22.dp)
            .wrapContentWidth()
            .clip(NShapes.chip)
            .background(NColors.g57, NShapes.chip)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text.uppercase(),
            style = NTheme.typography.monoSmall.copy(fontSize = 11.5.sp),
            color = NColors.negro,
        )
    }
}

@Preview(name = "NChip", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NChipPreview() {
    NothingTheme { NChip(text = "12 MP") }
}
