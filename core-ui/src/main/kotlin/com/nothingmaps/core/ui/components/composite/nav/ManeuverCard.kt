package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.basic.nDropShadow
import com.nothingmaps.core.ui.components.viz.DotMatrixManeuver
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

private val CARD_WIDTH = 388.dp
private val CARD_RADIUS = RoundedCornerShape(24.dp)
private val LUEGO_ROW_HEIGHT = 40.dp

/**
 * Tarjeta de maniobra de navegación (brief §9.5/§9.6, maquetas 07/08): 388 dp de ancho, fondo negro,
 * borde 1 dp `g16`, radio 24, sombra difusa. [DotMatrixManeuver] 68 dp a la izquierda y, a la derecha,
 * la distancia ya formateada («130 m») en `big-dot 52` con el nombre de la vía en 17sp/500 truncado.
 * Si hay [nextKind] se añade la fila «LUEGO» (40 dp, borde superior `g20`) con el icono UI de la
 * siguiente maniobra y su nombre en 14sp `g79`. `kind = LLEGADA` sustituye la distancia por «Has
 * llegado» (§9.5, «Al llegar»). `recalculating = true` anima la matriz en bucle y el texto
 * «Recalculando…» en vez de la distancia, mientras se pide la ruta nueva a Valhalla.
 *
 * Posición (12, 42) de la maqueta: la decide quien la coloca sobre el mapa, vía [modifier].
 */
@Composable
fun ManeuverCard(
    kind: ManeuverKind,
    distanceText: String,
    streetName: String?,
    modifier: Modifier = Modifier,
    nextKind: ManeuverKind? = null,
    nextStreetName: String? = null,
    recalculating: Boolean = false,
    width: Dp = CARD_WIDTH,
    /**
     * Coche (D-29): la distancia en Doto con la unidad aparte en `subtitle` («1,2» + «km», no se parte en dos líneas)
     * y, si además es [compact] (pantalla partida), matriz de 44 dp y Doto 36.
     */
    car: Boolean = false,
    compact: Boolean = false,
) {
    Column(
        modifier = modifier
            .width(width)
            .nDropShadow(shape = CARD_RADIUS, blur = 20.dp, offsetY = 8.dp)
            .clip(CARD_RADIUS)
            .background(NColors.negro, CARD_RADIUS)
            .border(1.dp, NColors.g16, CARD_RADIUS),
    ) {
        Row(
            modifier = Modifier.padding(if (compact) 12.dp else if (car) 14.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DotMatrixManeuver(kind = kind, size = if (compact) 44.dp else if (car) 50.dp else 68.dp, loading = recalculating)
            Column(modifier = Modifier.padding(start = if (compact) 12.dp else 16.dp)) {
                val headline = when {
                    kind == ManeuverKind.LLEGADA -> stringResource(R.string.man_llegada)
                    recalculating -> stringResource(R.string.nav_recalculando)
                    else -> distanceText
                }
                val split = headline.lastIndexOf(' ')
                if (car && headline == distanceText && split > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        // Coche: 44 sp (entre MID y BIG; a 52 la tarjeta quedaba grande, cliente 8-oct).
                        Text(
                            text = headline.substring(0, split),
                            style = NTheme.typography.bigDot.copy(fontSize = if (compact) 36.sp else 44.sp),
                            color = NColors.g95,
                        )
                        Text(
                            text = headline.substring(split + 1),
                            style = NTheme.typography.subtitle,
                            color = NColors.g57,
                            modifier = Modifier.padding(start = 6.dp, bottom = if (compact) 6.dp else 8.dp),
                        )
                    }
                } else if (car) {
                    Text(
                        text = headline,
                        style = NTheme.typography.subtitle,
                        color = NColors.g95,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    DotoText(text = headline, role = DotoRole.BIG)
                }
                if (!streetName.isNullOrBlank()) {
                    Text(
                        text = streetName,
                        style = NTheme.typography.subtitle,
                        color = NColors.g95,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (nextKind != null) {
            NDivider(startIndent = 0.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (car) 34.dp else LUEGO_ROW_HEIGHT)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.section_luego).uppercase(),
                    style = NTheme.typography.section,
                    color = NColors.g57,
                )
                Icon(
                    painter = painterResource(NIcons.maneuver(nextKind)),
                    contentDescription = null,
                    tint = NColors.g79,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .size(18.dp),
                )
                Text(
                    text = nextStreetName.orEmpty(),
                    style = NTheme.typography.body.copy(fontSize = 14.sp),
                    color = NColors.g79,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(name = "ManeuverCard — con LUEGO", widthDp = 420, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ManeuverCardPreview() {
    NothingTheme {
        ManeuverCard(
            kind = ManeuverKind.DERECHA,
            distanceText = "130 m",
            streetName = "Ronda Norte",
            nextKind = ManeuverKind.IZQUIERDA,
            nextStreetName = "Calle Mayor",
        )
    }
}

@Preview(name = "ManeuverCard — recalculando", widthDp = 420, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ManeuverCardRecalculatingPreview() {
    NothingTheme {
        ManeuverCard(
            kind = ManeuverKind.DERECHA,
            distanceText = "130 m",
            streetName = "Ronda Norte",
            recalculating = true,
        )
    }
}

@Preview(name = "ManeuverCard — llegada", widthDp = 420, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ManeuverCardArrivedPreview() {
    NothingTheme {
        ManeuverCard(kind = ManeuverKind.LLEGADA, distanceText = "0 m", streetName = null)
    }
}
