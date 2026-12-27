package com.nothingmaps.feature.place

import com.nothingmaps.core.domain.place.OpeningHours
import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.model.OpenState
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceDetails
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.WheelchairAccess
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.ui.model.UndoUi
import java.time.LocalDateTime

/**
 * Ficha de lugar colapsada (D-46, brief §9.3 recortado a la cabecera; G.7, plan-guardados.md §2.7): se abre en el
 * slot `placeSheet(placeId, onDirections, onDismiss)` de Explorar (D-19/D-46) cuando el ajuste `openPlaceSheet`
 * está activado. Usa [com.nothingmaps.core.ui.components.saved.PlaceSheetHeader] (G.5, sin tocar) para nombre,
 * categoría/dirección y distancia; añade la hoja «Guardar en» (mismo [SaveTargets]/`SaveToListSheet` que el
 * planificador, G.9) y «Compartir» (texto + `geo:`, fuera del contrato de plan-guardados.md pero pedido en el
 * encargo del brief §9.3).
 *
 * [title]/[subtitle]/[distance]/[isSaved]/[canSave] van directos a `PlaceSheetHeader`. Filas sin dato (subtítulo o
 * distancia) se omiten solas: `PlaceSheetHeader` ya no las pinta si son `null` (§14).
 */
data class PlaceSheetUiState(
    val title: String = "",
    val subtitle: String? = null,
    val distance: String? = null,
    val isSaved: Boolean = false,
    val canSave: Boolean = false,
    val saveTargets: SaveTargets? = null,
    val toast: PlaceToastUi? = null,
    val loading: Boolean = true,
    /** Filas de información de la ficha (brief §9.3, tarjeta de información): dirección ya desde el [Place]; el resto
     *  llega de las etiquetas OSM del elemento (`PlaceDetailsRepository`) y aparece solo si existe. */
    val info: PlaceInfoUi = PlaceInfoUi(),
    /** Líneas y próximas salidas, solo si el lugar es una parada o estación de transporte con datos ([StopTransitUi]). */
    val transit: StopTransitUi? = null,
)

/**
 * Datos de la tarjeta de información. Todo `null` = fila omitida (§14). [hoursRaw] es el `opening_hours` tal cual de
 * OSM: si [openState] es `null` no se supo interpretar y se enseña el texto sin tocar; si [alwaysOpen], «Abierto 24 horas».
 */
data class PlaceInfoUi(
    val hoursRaw: String? = null,
    val openState: OpenState? = null,
    val alwaysOpen: Boolean = false,
    val address: String? = null,
    val phone: String? = null,
    val website: String? = null,
    val cuisine: String? = null,
    val wheelchair: WheelchairAccess? = null,
    val elevationM: Int? = null,
    val description: String? = null,
    val wikipediaUrl: String? = null,
) {
    /** Número de filas que pintará la tarjeta (para dimensionar la hoja). */
    val rowCount: Int
        get() = listOf(
            hoursRaw != null, address != null, phone != null, website != null, cuisine != null, wheelchair != null,
            elevationM != null, description != null, wikipediaUrl != null,
        ).count { it }

    companion object {
        /** Sin red (o antes de que conteste): lo que ya sabe el [Place], hoy solo la dirección. */
        fun from(place: Place): PlaceInfoUi = PlaceInfoUi(address = place.address)

        /** Con las etiquetas OSM del elemento; la hora [now] decide «Abierto ahora»/«Cerrado» (se calcula al abrir la ficha). */
        fun from(place: Place, details: PlaceDetails, now: LocalDateTime): PlaceInfoUi {
            val hours = OpeningHours.parse(details.openingHoursRaw, now.toLocalDate())
            return PlaceInfoUi(
                hoursRaw = details.openingHoursRaw,
                openState = hours?.takeUnless { it.isAlwaysOpen }?.stateAt(now),
                alwaysOpen = hours?.isAlwaysOpen == true,
                address = details.address ?: place.address,
                phone = details.phone,
                website = details.website,
                cuisine = details.cuisine,
                wheelchair = details.wheelchair,
                elevationM = details.elevationM,
                description = details.description,
                wikipediaUrl = details.wikipediaUrl,
            )
        }
    }
}

/** Acción de la píldora tras tocar la estrella (plan §4): «Guardado en Favoritos · CAMBIAR» abre la hoja «Guardar
 *  en» (lista Quiero ir, Casa, Trabajo, propias); «Quitado de Favoritos · DESHACER» vuelve a tocar la estrella. */
enum class PlaceToastAction { CAMBIAR, DESHACER }
data class PlaceToastUi(val undo: UndoUi, val action: PlaceToastAction)

sealed interface PlaceSheetEvent {
    data object Directions : PlaceSheetEvent
    /** «Compartir» (brief §9.3): no está en el contrato de plan-guardados.md §2.7 (escrito antes de que el
     *  encargo pidiera este botón); se añade aquí, es un evento interno de este módulo. */
    data object Share : PlaceSheetEvent
    data object StarClicked : PlaceSheetEvent
    /** Tocar el teléfono (abre el marcador, sin llamar solo), la web o Wikipedia (abre el navegador). */
    data object PhoneClicked : PlaceSheetEvent
    data object WebsiteClicked : PlaceSheetEvent
    data object WikipediaClicked : PlaceSheetEvent
    data object ChangeListsClicked : PlaceSheetEvent
    data class ListToggled(val id: Long) : PlaceSheetEvent
    data class SpecialToggled(val kind: SpecialPlace) : PlaceSheetEvent
    data class NewList(val name: String) : PlaceSheetEvent
    data object ListsConfirmed : PlaceSheetEvent
    /** «Actualizar» / «Reintentar» de la sección de transporte: vuelve a pedir las salidas (y las líneas si fallaron). */
    data object TransitRefresh : PlaceSheetEvent
    /** Recalcula la cuenta atrás («en 3 min») con la hora actual, SIN red. Lo manda la ficha cada 30 s mientras se ve. */
    data object TransitTick : PlaceSheetEvent
    /** Chapa «+N»: enseña todas las líneas. */
    data object TransitShowAllLines : PlaceSheetEvent
    /** «Ver más» / «Ver menos» de las salidas. */
    data object TransitToggleDepartures : PlaceSheetEvent
    /** «Datos de transporte: Transitous»: abre la página de fuentes. */
    data object TransitSourceClicked : PlaceSheetEvent
    /** Cierra la hoja «Guardar en» si está abierta; si no, cierra toda la ficha (equivale a `onDismiss`). */
    data object Dismiss : PlaceSheetEvent
}

/** Glue interno (no forma parte del contrato entre módulos, que es solo la firma del slot `placeSheet`). */
sealed interface PlaceSheetEffect {
    data class Directions(val dest: PlannerDest) : PlaceSheetEffect
    data class ShareText(val text: String) : PlaceSheetEffect
    /** `ACTION_DIAL` (marcador con el número puesto: el usuario decide si llama). */
    data class Dial(val number: String) : PlaceSheetEffect
    data class OpenUrl(val url: String) : PlaceSheetEffect
    data object Close : PlaceSheetEffect
}
