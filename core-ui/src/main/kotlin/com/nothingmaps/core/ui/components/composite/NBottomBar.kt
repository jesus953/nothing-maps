package com.nothingmaps.core.ui.components.composite

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/** Elemento de [NBottomBar]: icono de `iconos/ui` + etiqueta ya en su forma final (sin mayúsculas). */
data class NBottomBarItem(val icon: Int, val label: String)

/**
 * Barra de navegación inferior (brief §7.7): 78 dp, fondo negro, borde superior 1 dp `g11`;
 * elementos parametrizables (D-08; en la app son los 4 de la maqueta: Explorar/Rutas/Guardados/Tú).
 * Icono 23 dp + etiqueta Space Mono 10.5sp MAYÚSC `+0.06em`; activo en `g95` con un punto rojo de
 * 4 dp encima del icono; inactivo `g48`.
 */
@Composable
fun NBottomBar(
    items: List<NBottomBarItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(NColors.negro)
            .navigationBarsPadding()
            .height(78.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(NColors.g11))
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 1.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val active = index == selectedIndex
                val color = if (active) NColors.g95 else NColors.g48
                // Toda la columna de la pestaña (ancho repartido y alto completo) es zona de toque: antes solo lo
                // era el icono + la etiqueta y había que acertar en un punto exacto para cambiar de pestaña.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelected(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(if (active) NColors.rojo else Color.Transparent),
                    )
                    Icon(
                        painter = painterResource(item.icon),
                        contentDescription = item.label,
                        tint = color,
                        modifier = Modifier.padding(top = 5.dp).size(23.dp),
                    )
                    Text(
                        text = item.label.uppercase(),
                        style = NTheme.typography.monoSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.06.em),
                        color = color,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "NBottomBar", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NBottomBarPreview() {
    NothingTheme {
        NBottomBar(
            items = listOf(
                NBottomBarItem(NIcons.mapa, "Explorar"),
                NBottomBarItem(NIcons.ruta, "Rutas"),
                NBottomBarItem(NIcons.estrella, "Guardados"),
                NBottomBarItem(NIcons.usuario, "Tú"),
            ),
            selectedIndex = 0,
            onSelected = {},
        )
    }
}
