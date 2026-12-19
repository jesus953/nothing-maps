package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.components.basic.NCard
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta resumen de `09_pasos` (brief §9.7): 64 dp, cuatro pares valor/etiqueta ya formateados
 * por el VM (`StepsUiState.summary`: minutos, km, +subida, hora de llegada) en `num` (Space
 * Grotesk 600 — el propio [com.nothingmaps.core.ui.theme.NTypography.num] documenta este uso en
 * `09`) + `section`.
 */
@Composable
fun SummaryCard(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    NCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (value, label) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = value, style = NTheme.typography.num, color = NColors.g95)
                    Text(
                        text = label.uppercase(),
                        style = NTheme.typography.section,
                        color = NColors.g57,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "SummaryCard", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SummaryCardPreview() {
    NothingTheme {
        SummaryCard(
            items = listOf("28" to "MIN", "1,5" to "KM", "+108" to "M", "10:52" to "LLEGADA"),
            modifier = Modifier.padding(16.dp),
        )
    }
}
