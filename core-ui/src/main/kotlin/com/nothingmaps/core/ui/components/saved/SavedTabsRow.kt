package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.components.basic.NPill
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.SavedTabUi
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Carrusel de píldoras de Guardados (brief §9.8, maqueta 10): Favoritos, Quiero ir, Rutas,
 * Marcadores (D-45) y las listas propias, cada una con su contador en mono; la seleccionada se
 * invierte ([NPill] ya lo hace). Gap 8, padding lateral 16 (brief §7.5).
 */
@Composable
fun SavedTabsRow(
    tabs: List<SavedTabUi>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tabs.size) { index ->
            val tab = tabs[index]
            NPill(
                text = tab.label,
                onClick = { onSelected(index) },
                icon = tab.icon,
                selected = index == selectedIndex,
                trailing = tab.count.toString(),
            )
        }
    }
}

@Preview(name = "SavedTabsRow — Favoritos seleccionada", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedTabsRowPreview() {
    NothingTheme {
        SavedTabsRow(
            tabs = listOf(
                SavedTabUi(label = "Favoritos", count = 4, icon = NIcons.estrellaLlena),
                SavedTabUi(label = "Quiero ir", count = 7, icon = NIcons.bandera),
                SavedTabUi(label = "Rutas", count = 3, icon = NIcons.ruta),
                SavedTabUi(label = "Marcadores", count = 5, icon = NIcons.marcador),
            ),
            selectedIndex = 0,
            onSelected = {},
        )
    }
}
