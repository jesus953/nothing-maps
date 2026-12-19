package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de datos «estilo referencia» (brief §7.2, maqueta 03): altura 58 dp, padding horizontal
 * 20 dp, icono 20 dp opcional a la izquierda (deja el texto a 54 dp del borde, como el margen de
 * [NDivider]), título + subtítulo separados por «·» en la misma línea, valor final en `mono 14`
 * en el extremo derecho (space-between). El valor se pasa en mayúsculas con `.uppercase()`, no en
 * el string de origen.
 */
@Composable
fun NDataRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    subtitle: String? = null,
    value: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = NColors.g57,
                modifier = Modifier.width(20.dp).height(20.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
        }
        Row(
            modifier = Modifier.weight(1f).wrapContentHeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = NTheme.typography.body,
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = " · $subtitle",
                    style = NTheme.typography.body,
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (value != null) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value.uppercase(),
                style = NTheme.typography.mono,
                color = NColors.g95,
                maxLines = 1,
            )
        }
    }
}

@Preview(name = "NDataRow — icono + subtítulo", widthDp = 380, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NDataRowFullPreview() {
    NothingTheme {
        NDataRow(icon = NIcons.reloj, title = "Abierto", subtitle = "Cierra a las 20:00")
    }
}

@Preview(name = "NDataRow — con valor", widthDp = 380, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NDataRowValuePreview() {
    NothingTheme {
        NDataRow(icon = NIcons.monte, title = "Altitud 104 m", subtitle = "Mirador a 150 m", value = "1,2 km")
    }
}

@Preview(name = "NDataRow — sin icono", widthDp = 380, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NDataRowNoIconPreview() {
    NothingTheme {
        NDataRow(title = "Cuesta del Castillo, s/n, Villamar")
    }
}
