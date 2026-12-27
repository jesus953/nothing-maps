package com.nothingmaps.feature.routes.planner

import com.nothingmaps.core.map.MapPoi
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.domain.saved.SaveTargets
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.core.ui.model.AlternativeUi
import com.nothingmaps.core.ui.model.ElevationUi
import com.nothingmaps.core.ui.model.ModeTabUi
import com.nothingmaps.core.ui.model.PlannerHeaderUi
import com.nothingmaps.core.ui.model.RouteTagUi
import com.nothingmaps.core.ui.model.StepUi
import com.nothingmaps.core.ui.model.TransitSheetUi
import com.nothingmaps.core.ui.model.UndoUi

/** Planificador (brief §9.4), recortado a hoy: sin `RouteOptions` (desplegable "más") todavía. */
data class PlannerUiState(
    val origin: Waypoint? = null,
    val destination: Waypoint? = null,
    val mode: TravelMode = TravelMode.COCHE,
    val tabs: Map<TravelMode, ModeTabUi> = emptyMap(),
    val routesOnMap: List<RouteDisplay> = emptyList(),
    val header: PlannerHeaderUi? = null,
    val meta: String? = null,
    val alternative: AlternativeUi? = null,
    val firstSteps: List<StepUi> = emptyList(),
    val tags: List<RouteTagUi> = emptyList(),
    val elevation: ElevationUi? = null,
    val offline: Boolean = false,
    val error: String? = null,
    val canStart: Boolean = false,
    // ---- G.9 (plan-guardados §2.7) ----
    /** null = no se puede guardar (sin destino o destino = mi ubicación); si no, si el destino está guardado. */
    val destinationSaved: Boolean? = null,
    /** Hoja «Guardar en» abierta (desde «CAMBIAR»); null = cerrada. */
    val saveTargets: SaveTargets? = null,
    /** Diálogo del nombre de «+ Nueva lista» abierto. */
    val newListDialog: Boolean = false,
    /** «Guardado en Favoritos · CAMBIAR» (4 s) o «Quitado de Favoritos · DESHACER». */
    val toast: PlannerToastUi? = null,
    /** Marcadores propios y guardados en el mapa del planificador (solo lectura, D-45). */
    val userMarkers: List<UserMarkerPin> = emptyList(),
    val savedPins: List<SavedPin> = emptyList(),
    // ---- Transporte público (pestaña «Transporte») ----
    /**
     * La pestaña de transporte está abierta. No es un [TravelMode] (no hay navegación guiada ni voz ni coche): con
     * ella, [mode] sigue siendo el último modo de navegación elegido, pero la hoja y el mapa son los del transporte.
     */
    val transitSelected: Boolean = false,
    /** Tiempo de la pestaña: null («— min») hasta que hay resultado; luego, el de la opción más rápida. */
    val transitTab: ModeTabUi = ModeTabUi(),
    val transit: TransitSheetUi = TransitSheetUi(),
    /** Cambia cuando el mapa tiene que encuadrar otra opción de transporte; null fuera de la pestaña. */
    val mapFitKey: String? = null,
)

enum class PlannerToastAction { CAMBIAR, DESHACER }

data class PlannerToastUi(val ui: UndoUi, val action: PlannerToastAction)

sealed interface PlannerEvent {
    data class ModeSelected(val m: TravelMode) : PlannerEvent
    data object AlternativeChosen : PlannerEvent
    data object Swap : PlannerEvent
    data object OriginClicked : PlannerEvent
    data object DestinationClicked : PlannerEvent
    // El VM recuerda qué campo se pidió al abrir el buscador (OriginClicked/DestinationClicked):
    // la pantalla no puede adivinarlo a partir del estado (bug: heurística incorrecta con destino ya elegido).
    data class PlacePicked(val placeId: String) : PlannerEvent
    data class DestinationDragged(val p: LatLng) : PlannerEvent
    data class PoiTapped(val poi: MapPoi) : PlannerEvent
    data object StartClicked : PlannerEvent
    data object StepsClicked : PlannerEvent
    data object Retry : PlannerEvent
    data object Back : PlannerEvent

    // ---- G.9: estrella del destino y hoja «Guardar en» (como la PlaceSheet) ----
    data object SaveDestinationClicked : PlannerEvent
    data object ToastActionClicked : PlannerEvent          // CAMBIAR → hoja «Guardar en»; DESHACER → vuelve a guardar
    data object ChangeListsClicked : PlannerEvent
    data class ListToggled(val id: Long) : PlannerEvent
    data class SpecialToggled(val kind: SpecialPlace) : PlannerEvent
    data object NewListClicked : PlannerEvent
    data class NewList(val name: String) : PlannerEvent
    data object NewListDismissed : PlannerEvent
    data object ListsConfirmed : PlannerEvent
    data object SaveSheetDismissed : PlannerEvent

    // Tocar un marcador propio o un guardado en el mapa lo pone de destino (como tocar un POI).
    data class UserMarkerTapped(val id: String) : PlannerEvent
    data class SavedPinTapped(val placeId: String) : PlannerEvent

    // ---- Transporte público: la red solo se usa con estos toques (pestaña, «Más tarde», «Reintentar») ----
    data object TransitSelected : PlannerEvent
    data class TransitOptionClicked(val id: String) : PlannerEvent
    data object TransitDetailClosed : PlannerEvent
    data object TransitLater : PlannerEvent
    data object TransitRetry : PlannerEvent
}

sealed interface PlannerEffect {
    data class OpenSearch(val purpose: com.nothingmaps.core.nav.SearchPurpose) : PlannerEffect
    data object OpenSteps : PlannerEffect
    data object OpenNavigation : PlannerEffect
    data object Close : PlannerEffect
}
