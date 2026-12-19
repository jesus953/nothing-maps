package com.nothingmaps.feature.saved.ui

import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.domain.saved.SavedTab
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.nav.SearchPurpose
import com.nothingmaps.core.ui.model.MarkerRowUi
import com.nothingmaps.core.ui.model.SavedPlaceCardUi
import com.nothingmaps.core.ui.model.SavedRouteRowUi
import com.nothingmaps.core.ui.model.SavedTabUi
import com.nothingmaps.core.ui.model.SpecialCardUi
import com.nothingmaps.core.ui.model.UndoUi

/**
 * Una píldora de [SavedTabsRow][com.nothingmaps.core.ui.components.saved.SavedTabsRow] (texto/contador, G.5) junto
 * al [SavedTab] al que salta (brief §9.8, G.8): `SavedTabUi` no lleva el id porque vive en `core-ui` y no puede
 * depender de `:feature-saved`.
 */
data class SavedTabRowUi(val tab: SavedTab, val ui: SavedTabUi)

/** Diálogos de texto de Guardados (brief §9.8): nueva lista propia, renombrar o confirmar el borrado de una. */
sealed interface SavedDialogUi {
    data object NuevaLista : SavedDialogUi
    data class Renombrar(val id: Long, val name: String) : SavedDialogUi
    data class ConfirmarBorrado(val id: Long, val name: String) : SavedDialogUi
    /** Nombre de una ruta (guardada o del historial): pone `savedName` sobre el mismo viaje, como la pestaña Rutas. */
    data class RenombrarRuta(val tripId: String, val name: String) : SavedDialogUi
    /** Nombre propio de un lugar guardado (cualquier lista, Casa o Trabajo). */
    data class RenombrarLugar(val placeId: String, val name: String) : SavedDialogUi
    data class RenombrarMarcador(val id: String, val name: String) : SavedDialogUi
}

/** Estado de la pantalla Guardados (brief §9.8, plan-guardados.md §2.7, G.8). */
data class SavedUiState(
    val tabs: List<SavedTabRowUi> = emptyList(),
    /** Pestaña activa; por defecto Favoritos ([com.nothingmaps.core.model.SavedListIds.FAVORITOS]). */
    val selected: SavedTab? = null,
    /** Solo rellenos cuando [selected] es la lista Favoritos; si faltan, la fila es «Añadir casa/trabajo». */
    val home: SpecialCardUi? = null,
    val work: SpecialCardUi? = null,
    /** Tarjetas 112 dp de la lista activa (vacío en Rutas y Marcadores). */
    val places: List<SavedPlaceCardUi> = emptyList(),
    /** Solo en la pestaña Marcadores (D-45; antes «Etiquetas», renombrada 2026-09-26). */
    val markers: List<MarkerRowUi> = emptyList(),
    /** «RUTAS GUARDADAS»: en Favoritos (como la maqueta) y en Rutas. */
    val savedRoutes: List<SavedRouteRowUi> = emptyList(),
    /** «HISTORIAL»: solo en Rutas, todos los viajes (D-41). */
    val history: List<SavedRouteRowUi> = emptyList(),
    /** Hoja «Guardar en» abierta desde [SavedEvent.PlaceMenu]; delega en `SaveToListController`. */
    val saveTargets: SaveTargets? = null,
    val dialog: SavedDialogUi? = null,
    /** «Ruta borrada · DESHACER» (5 s, G.10: mismo patrón que la pestaña «Rutas» de grabar, `RecordViewModel`);
     *  `null` = sin píldora. Se pinta con [com.nothingmaps.core.ui.components.saved.UndoPill]. */
    val undo: UndoUi? = null,
    val loading: Boolean = true,
)

sealed interface SavedEvent {
    data class TabSelected(val tab: SavedTab) : SavedEvent

    /** `mas`: abre el menú con Nueva lista / Casa / Trabajo (la propia pantalla decide qué mostrar). */
    data object MenuClicked : SavedEvent
    data object NewListClicked : SavedEvent
    data class NewListConfirmed(val name: String) : SavedEvent
    data class RenameListClicked(val id: Long, val name: String) : SavedEvent
    data class RenameList(val id: Long, val name: String) : SavedEvent
    data class DeleteListClicked(val id: Long, val name: String) : SavedEvent

    /** Borra; si [id] es Favoritos o Quiero ir, no hace nada (esas dos no se borran nunca). */
    data class DeleteList(val id: Long) : SavedEvent
    data object DialogDismissed : SavedEvent

    data class PlaceClicked(val placeId: String) : SavedEvent
    data class DirectionsClicked(val placeId: String) : SavedEvent

    /** «Guardar en…», «Quitar de la lista», Casa/Trabajo. */
    data class PlaceMenu(val placeId: String) : SavedEvent
    data class RemoveFromList(val placeId: String) : SavedEvent
    data class PlaceRenameClicked(val placeId: String) : SavedEvent
    data class RenamePlace(val placeId: String, val name: String) : SavedEvent

    /** Definido → Explorar (FocusPlace); sin definir → Buscar ELEGIR_*. */
    data class SpecialClicked(val kind: SpecialPlace) : SavedEvent
    data class SpecialPicked(val kind: SpecialPlace, val placeId: String) : SavedEvent

    data class MarkerClicked(val id: String) : SavedEvent
    data class MarkerDirections(val id: String) : SavedEvent
    data class MarkerRenameClicked(val id: String) : SavedEvent
    data class RenameMarker(val id: String, val name: String) : SavedEvent

    data class RouteClicked(val tripId: String) : SavedEvent
    data class RouteDeleted(val tripId: String) : SavedEvent
    data class RouteRenameClicked(val tripId: String, val title: String) : SavedEvent
    data class RenameRoute(val tripId: String, val name: String) : SavedEvent

    /** «DESHACER» de la píldora tras [RouteDeleted] (G.10, 5 s). */
    data object UndoClicked : SavedEvent

    data object ExploreTabClicked : SavedEvent
    data object RoutesTabClicked : SavedEvent
    data object SettingsTabClicked : SavedEvent  // pestaña «Tú» → Ajustes

    // Hoja «Guardar en» (SaveToListController)
    data class ListToggled(val id: Long) : SavedEvent
    data class SpecialToggled(val kind: SpecialPlace) : SavedEvent
    data class SaveTargetsNewList(val name: String) : SavedEvent
    data object SaveTargetsConfirmed : SavedEvent
    data object SaveTargetsDismissed : SavedEvent
}

sealed interface SavedEffect {
    data class FocusPlace(val placeId: String) : SavedEffect
    data class FocusMarker(val id: String) : SavedEffect
    data class OpenPlanner(val dest: PlannerDest) : SavedEffect
    data class PickSpecial(val purpose: SearchPurpose) : SavedEffect
    data class OpenTrip(val tripId: String) : SavedEffect
    data object OpenExplore : SavedEffect
    data object OpenRoutes : SavedEffect
    data object OpenSettings : SavedEffect
}
