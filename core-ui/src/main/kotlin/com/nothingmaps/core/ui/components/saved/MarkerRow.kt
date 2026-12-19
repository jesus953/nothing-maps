package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.icons.MarkerIcons
import com.nothingmaps.core.ui.model.MarkerRowUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de un marcador propio en la pestaña «Marcadores» (D-45, brief §9.8; respuesta del cliente
 * 2026-09-26: la lista se llama «Marcadores», no «Etiquetas»): disco 40 dp `g11` con su icono
 * `g95`, nombre (ya resuelto a «Marcador» si no tiene, por quien arma [MarkerRowUi]) y dirección.
 */
@Composable
fun MarkerRow(marker: MarkerRowUi, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(NColors.g11, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(MarkerIcons.drawable(marker.icon)),
                contentDescription = stringResource(R.string.cd_marker_row_icon),
                tint = NColors.g95,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                text = marker.name,
                style = NTheme.typography.body.copy(fontSize = 16.sp),
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (marker.address != null) {
                Text(
                    text = marker.address,
                    style = NTheme.typography.body2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(name = "MarkerRow — con nombre y dirección", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun MarkerRowPreview() {
    NothingTheme {
        MarkerRow(
            marker = MarkerRowUi(id = "1", icon = MarkerIcon.BARCO, name = "Casa de Juan", address = "Calle Murcia, 14"),
            onClick = {},
        )
    }
}

@Preview(name = "MarkerRow — sin nombre ni dirección", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun MarkerRowFallbackPreview() {
    NothingTheme {
        MarkerRow(
            marker = MarkerRowUi(id = "2", icon = MarkerIcon.PUNTO, name = "Marcador", address = null),
            onClick = {},
        )
    }
}
