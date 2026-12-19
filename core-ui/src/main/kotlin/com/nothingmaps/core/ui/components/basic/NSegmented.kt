package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Segmentado (brief §7.9, maqueta 11 «KM / MI»): altura 30, radio 8, fondo negro, borde `g28`;
 * opción activa fondo `g95` texto negro; inactiva texto `g57`. Space Mono 11sp, mayúsculas con
 * `.uppercase()` (nunca en el string de origen).
 */
@Composable
fun <T> NSegmented(
    options: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    labelOf: (T) -> String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(30.dp)
            .wrapContentWidth()
            .clip(NShapes.segmented)
            .background(NColors.negro, NShapes.segmented)
            .border(1.dp, NColors.g28, NShapes.segmented)
            .padding(2.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .wrapContentWidth()
                    .clip(NShapes.segmented)
                    .background(if (on) NColors.g95 else Color.Transparent, NShapes.segmented)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = { onSelected(option) },
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option).uppercase(),
                    style = NTheme.typography.monoSmall.copy(fontSize = 11.sp),
                    color = if (on) NColors.negro else NColors.g57,
                )
            }
        }
    }
}

@Preview(name = "NSegmented — KM/MI", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSegmentedPreview() {
    NothingTheme {
        NSegmented(
            options = listOf("KM", "MI"),
            selected = "KM",
            onSelected = {},
            labelOf = { it },
        )
    }
}
