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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.model.SavedRouteRowUi
import com.nothingmaps.core.ui.model.travelModeIcon
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Fila de «RUTAS GUARDADAS» / «HISTORIAL» (brief §9.8, maqueta 10): 54 dp, icono del modo en disco
 * `g11`, nombre + «6,4 km · 28 min · +40 m» (ya formateado), y [RouteLineSample] del modo a la
 * derecha (§5: la misma codificación que en el mapa).
 *
 * [onLongClick] (G.10, opcional): pulsación larga para «Borrar» (mismo patrón que la pulsación
 * larga de la pestaña «Rutas» de grabar, `RecordScreen`/`TripRow`); `null` la deja igual que antes.
 */
@Composable
fun SavedRouteRow(route: SavedRouteRowUi, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(NColors.g11, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(travelModeIcon(route.mode)),
                contentDescription = null,
                tint = NColors.g95,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                text = route.title,
                style = NTheme.typography.body,
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = route.statsLabel,
                style = NTheme.typography.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RouteLineSample(mode = route.mode)
    }
}

@Preview(name = "SavedRouteRow — bici", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedRouteRowBiciPreview() {
    NothingTheme {
        SavedRouteRow(
            route = SavedRouteRowUi(tripId = "1", mode = TravelMode.BICI, title = "Vuelta al río", statsLabel = "6,4 km · 28 min · +40 m"),
            onClick = {},
        )
    }
}

@Preview(name = "SavedRouteRow — a pie", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun SavedRouteRowPiePreview() {
    NothingTheme {
        SavedRouteRow(
            route = SavedRouteRowUi(tripId = "2", mode = TravelMode.PIE, title = "Paseo del faro", statsLabel = "3,1 km · 42 min"),
            onClick = {},
        )
    }
}
