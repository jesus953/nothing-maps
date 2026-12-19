package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta de contenido (brief §7.2): fondo `g11`, radio 18 dp por defecto (20 dp para la tarjeta
 * principal de la ficha, vía [shape]). Nunca metas una `NCard` dentro de otra: dentro de una
 * tarjeta se usan separadores [NDivider] o bloques `negro`, nunca otra `g11`.
 */
@Composable
fun NCard(
    modifier: Modifier = Modifier,
    shape: Shape = NShapes.card,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .background(NColors.g11, shape),
    ) {
        content()
    }
}

@Preview(name = "NCard — contenido", widthDp = 200, heightDp = 120, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NCardPreview() {
    NothingTheme {
        NCard(modifier = Modifier.padding(16.dp)) {
            Box(modifier = Modifier.padding(20.dp)) {}
        }
    }
}

@Preview(name = "NCard — ficha (20dp)", widthDp = 200, heightDp = 120, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NCardPlacePreview() {
    NothingTheme {
        NCard(modifier = Modifier.padding(16.dp), shape = RoundedCornerShape(20.dp)) {
            Box(modifier = Modifier.padding(20.dp)) {}
        }
    }
}
