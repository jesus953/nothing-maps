package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Separador (brief §7.2): 1 dp `g28`, con el mismo margen izquierdo que el texto de la fila
 * (54 dp cuando la fila tiene icono, 0 dp si no).
 */
@Composable
fun NDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp,
) {
    Spacer(
        modifier = modifier
            .padding(start = startIndent)
            .fillMaxWidth()
            .height(1.dp)
            .background(NColors.g28),
    )
}

@Preview(name = "NDivider — sin icono", widthDp = 300, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NDividerPreview() {
    NothingTheme { NDivider() }
}

@Preview(name = "NDivider — con icono (54dp)", widthDp = 300, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NDividerIndentedPreview() {
    NothingTheme { NDivider(startIndent = 54.dp) }
}
