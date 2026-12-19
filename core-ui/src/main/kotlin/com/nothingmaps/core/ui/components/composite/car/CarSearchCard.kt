package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/** Una entrada de la lista de Buscar del coche: cabecera de sección o fila tocable. */
sealed interface CarListEntry {
    data class Header(val title: String) : CarListEntry

    /** [iconTint] null = `g95`; [trailing] = distancia («2,8 km»). [key] lo devuelve el toque. */
    data class Item(
        val key: String,
        val icon: Int,
        val title: String,
        val subtitle: String? = null,
        val trailing: String? = null,
        val iconTint: Color? = null,
    ) : CarListEntry
}

/**
 * Buscar del coche con nuestro estilo (petición del cliente, 8-oct): arriba el campo «Buscar destino…» (fondo `g11`,
 * radio 27, como el `NSearchBar` del móvil) que abre el teclado de Android Auto y el `mic`; debajo, por secciones
 * (`section` `g57`), Casa/Trabajo, guardados, recientes o resultados, filas de 52 dp con icono, nombre, detalle y
 * distancia en mono. La lista se desplaza arrastrando en la pantalla del coche ([listState], la mueve el mapa).
 */
@Composable
fun CarSearchCard(
    query: String,
    hint: String,
    entries: List<CarListEntry>,
    loading: Boolean,
    message: String?,
    loadingLabel: String,
    onBack: () -> Unit,
    onType: () -> Unit,
    onMic: () -> Unit,
    onPick: (key: String) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CAR_SEARCH_WIDTH,
    maxHeight: Dp = Dp.Unspecified,
    listState: LazyListState = rememberLazyListState(),
) {
    Column(
        modifier = modifier
            .width(width)
            .then(if (maxHeight != Dp.Unspecified) Modifier.heightIn(max = maxHeight) else Modifier)
            .clip(NShapes.card)
            .background(NColors.negro, NShapes.card)
            .border(1.dp, NColors.g20, NShapes.card),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
        ) {
            NIconButton(icon = NIcons.atras, contentDescription = null, onClick = onBack, background = NColors.negro)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NColors.g11, RoundedCornerShape(22.dp))
                    .clickable(onClick = onType)
                    .padding(start = 14.dp, end = 4.dp),
            ) {
                Icon(painterResource(NIcons.buscar), null, tint = NColors.g57, modifier = Modifier.size(18.dp))
                Text(
                    text = query.ifBlank { hint },
                    style = NTheme.typography.body,
                    color = if (query.isBlank()) NColors.g57 else NColors.g95,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                )
                NIconButton(icon = NIcons.mic, contentDescription = null, onClick = onMic, size = 36.dp, background = NColors.g11)
            }
        }
        when {
            loading -> Note(loadingLabel.uppercase())
            message != null -> Note(message)
            else -> LazyColumn(state = listState, modifier = Modifier.padding(bottom = 8.dp)) {
                itemsIndexed(entries, key = { i, e -> if (e is CarListEntry.Item) e.key else "h$i" }) { _, entry ->
                    when (entry) {
                        is CarListEntry.Header -> Text(
                            text = entry.title.uppercase(),
                            style = NTheme.typography.section,
                            color = NColors.g57,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 4.dp),
                        )
                        is CarListEntry.Item -> CarListItemRow(entry, onClick = { onPick(entry.key) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun CarListItemRow(item: CarListEntry.Item, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Icon(painterResource(item.icon), null, tint = item.iconTint ?: NColors.g95, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = NTheme.typography.body.copy(fontSize = 16.sp),
                color = NColors.g95,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.subtitle?.let {
                Text(
                    text = it,
                    style = NTheme.typography.body.copy(fontSize = 13.sp),
                    color = NColors.g57,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item.trailing?.let { Text(text = it, style = NTheme.typography.monoSmall, color = NColors.g57) }
    }
}

@Composable
private fun Note(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp)) {
        Text(text = text, style = NTheme.typography.monoSmall, color = NColors.g57)
    }
}

/** Buscar es más ancha que las demás tarjetas: aquí manda la lista, no el mapa. */
val CAR_SEARCH_WIDTH: Dp = 420.dp

@Preview(name = "CarSearchCard", widthDp = 440, heightDp = 380, showBackground = true, backgroundColor = 0xFF232323)
@Composable
private fun CarSearchCardPreview() {
    NothingTheme {
        CarSearchCard(
            query = "",
            hint = "Buscar destino",
            entries = listOf(
                CarListEntry.Item("casa", NIcons.casa, "Casa", "Calle Mayor 3, Madrid", "4,1 km"),
                CarListEntry.Header("Guardados"),
                CarListEntry.Item("f1", NIcons.estrellaLlena, "Gasolinera", "Chamberí", "2,8 km", NColors.amarillo),
                CarListEntry.Header("Recientes"),
                CarListEntry.Item("r1", NIcons.reloj, "Supermercado", "Arganzuela", "12 km", NColors.g57),
            ),
            loading = false,
            message = null,
            loadingLabel = "Buscando",
            onBack = {},
            onType = {},
            onMic = {},
            onPick = {},
            modifier = Modifier.padding(10.dp),
        )
    }
}
