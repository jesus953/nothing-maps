package com.nothingmaps.core.ui.components.composite.car

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import com.nothingmaps.core.ui.R
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.composite.routes.AlternativeRow
import com.nothingmaps.core.ui.components.composite.routes.RouteSheetHeader
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.AlternativeUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme
import androidx.compose.runtime.withFrameMillis

/** Una ruta de la tarjeta del coche: minutos para el héroe, línea meta y «por …», y lo que enseña como alternativa. */
data class CarRouteCardOption(
    val minutes: String,
    val meta: String,
    val via: String?,
    val timeLabel: String,
    val distanceLabel: String,
)

/**
 * Vista previa del coche con el estilo del planificador del móvil (petición del cliente, DHU 8-oct: la tarjeta de
 * Android Auto no admite nuestro estilo). Se pinta en la superficie del mapa del coche, encima de la ruta:
 * cabecera con «atrás» y el destino, [RouteSheetHeader] (minutos en Doto + meta), «por …», [AlternativeRow] por cada
 * ruta no elegida y «Iniciar» ([NButton] primario). Con [countdownStartMs] («Ir directo»), el botón cuenta los
 * segundos que quedan. Sin rutas aún ([loading]): [loadingLabel] y el botón apagado.
 */
@Composable
fun CarRouteCard(
    title: String,
    options: List<CarRouteCardOption>,
    selected: Int,
    loading: Boolean,
    loadingLabel: String,
    startLabel: String,
    onBack: () -> Unit,
    onSelect: (Int) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CAR_CARD_WIDTH,
    countdownStartMs: Long? = null,
    countdownMs: Long = 0,
) {
    var secondsLeft by remember(countdownStartMs) { mutableStateOf<Long?>(null) }
    LaunchedEffect(countdownStartMs, countdownMs) {
        val start = countdownStartMs ?: return@LaunchedEffect
        while (true) {
            val left = countdownMs - (SystemClock.uptimeMillis() - start)
            secondsLeft = ((left + 999) / 1000).coerceAtLeast(0)
            if (left <= 0) break
            withFrameMillis { } // cada fotograma, como la píldora: los dos cambian de segundo a la vez
        }
    }
    Column(
        modifier = modifier
            .width(width)
            .clip(NShapes.card)
            .background(NColors.negro, NShapes.card)
            .border(1.dp, NColors.g20, NShapes.card)
            .padding(bottom = 16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 16.dp, top = 6.dp),
        ) {
            NIconButton(
                icon = NIcons.atras,
                contentDescription = null,
                onClick = onBack,
                background = NColors.negro,
            )
            Text(
                text = title,
                style = NTheme.typography.title.copy(fontSize = 18.sp),
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        val option = options.getOrNull(selected)
        if (loading || option == null) {
            Text(
                text = loadingLabel.uppercase(),
                style = NTheme.typography.monoSmall,
                color = NColors.g57,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            )
        } else {
            RouteSheetHeader(
                minutesLabel = option.minutes,
                mode = TravelMode.COCHE,
                meta = option.meta,
                modifier = Modifier.padding(top = 4.dp),
            )
            option.via?.let {
                Text(
                    text = it,
                    style = NTheme.typography.body.copy(fontSize = 14.sp),
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            options.forEachIndexed { index, other ->
                if (index != selected && width < CAR_CARD_COMPACT) {
                    CompactAlternativeRow(other, onChoose = { onSelect(index) })
                } else if (index != selected) {
                    AlternativeRow(
                        mode = TravelMode.COCHE,
                        alternative = AlternativeUi(timeLabel = other.timeLabel, distanceLabel = other.distanceLabel),
                        onChoose = { onSelect(index) },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    )
                }
            }
        }
        val left = secondsLeft
        NButton(
            text = if (left != null && left > 0) "$startLabel · $left" else startLabel,
            onClick = onStart,
            enabled = !loading && option != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
        )
    }
}

/** La [AlternativeRow] del móvil en dos líneas («ALTERNATIVA» / «7 min · 3,4 km») para la tarjeta estrecha. */
@Composable
private fun CompactAlternativeRow(option: CarRouteCardOption, onChoose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.alternative_label).uppercase(),
                style = NTheme.typography.section,
                color = NColors.g57,
            )
            Text(
                text = "${option.timeLabel} · ${option.distanceLabel}",
                style = NTheme.typography.body,
                color = NColors.g95,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, NColors.g20, RoundedCornerShape(14.dp))
                .clickable(onClick = onChoose)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = stringResource(R.string.action_elegir).uppercase(), style = NTheme.typography.monoSmall, color = NColors.g95)
        }
    }
}

/** Ancho de la tarjeta (como la de Android Auto en un 800×480, algo más estrecha para dejar ver la ruta). */
val CAR_CARD_WIDTH: Dp = 272.dp

/** Ancho mínimo (pantalla partida del coche, ~440 dp de mapa). */
val CAR_CARD_MIN_WIDTH: Dp = 210.dp

/** Por debajo de este ancho, las tarjetas del coche van en versión compacta. */
val CAR_CARD_COMPACT: Dp = 260.dp

@Preview(name = "CarRouteCard", widthDp = 320, heightDp = 380, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun CarRouteCardPreview() {
    NothingTheme {
        CarRouteCard(
            title = "Gasolinera",
            options = listOf(
                CarRouteCardOption("5", "2,8 km · Llegada 03:02", "por Calle de Tíjola", "5 min", "2,8 km"),
                CarRouteCardOption("7", "3,4 km · Llegada 03:04", null, "7 min", "3,4 km"),
            ),
            selected = 0,
            loading = false,
            loadingLabel = "Calculando ruta",
            startLabel = "Iniciar",
            onBack = {},
            onSelect = {},
            onStart = {},
            modifier = Modifier.padding(10.dp),
        )
    }
}
