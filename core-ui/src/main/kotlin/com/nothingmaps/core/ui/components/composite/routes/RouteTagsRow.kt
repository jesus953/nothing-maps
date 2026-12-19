package com.nothingmaps.core.ui.components.composite.routes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.components.basic.NTag
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.RouteTagUi
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de tags de la ruta a pie (brief §9.4): «SENDERO 490 M» con `monte`, «ESCALERAS» con
 * `escaleras`, «SOMBRA PARCIAL» sin icono. Carrusel horizontal, gap 8, con [NTag].
 */
@Composable
fun RouteTagsRow(tags: List<RouteTagUi>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag -> NTag(text = tag.text, icon = tag.icon) }
    }
}

@Preview(name = "RouteTagsRow", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun RouteTagsRowPreview() {
    NothingTheme {
        RouteTagsRow(
            tags = listOf(
                RouteTagUi("Sendero 490 m", NIcons.monte),
                RouteTagUi("Escaleras", NIcons.escaleras),
                RouteTagUi("Sombra parcial"),
            ),
        )
    }
}
