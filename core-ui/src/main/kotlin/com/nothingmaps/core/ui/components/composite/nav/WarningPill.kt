package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Píldora de aviso bajo la tarjeta de maniobra (brief §9.5): icono `aviso` amarillo 15 dp + texto.
 * Solo se pinta si hay incidencias; Valhalla no las da hoy, así que el hueco lo llena
 * `TrafficIncidentsProvider` (vacío, `feature-navigation`) — este composable solo pinta lo que le
 * pasen, sin decidir si hay o no aviso.
 */
@Composable
fun WarningPill(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(36.dp)
            .wrapContentWidth()
            .clip(NShapes.pill)
            .background(NColors.g11, NShapes.pill)
            .border(1.dp, NColors.g20, NShapes.pill)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(NIcons.aviso),
            contentDescription = stringResource(R.string.cd_warning),
            tint = NColors.amarillo,
            modifier = Modifier.size(15.dp),
        )
        Text(text = text, style = NTheme.typography.body.copy(fontSize = 14.sp), color = NColors.g95)
    }
}

@Preview(name = "WarningPill", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun WarningPillPreview() {
    NothingTheme { WarningPill(text = "Obras en Ronda Norte") }
}
