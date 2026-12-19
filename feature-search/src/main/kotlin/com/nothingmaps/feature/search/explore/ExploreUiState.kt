package com.nothingmaps.feature.search.explore

import com.nothingmaps.core.map.MapPoi
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.nav.PlannerDest
import com.nothingmaps.core.ui.model.UndoUi

/**
 * Estado de Explorar (brief §9.1, plan-guardados.md §2.7, G.7): pulsación larga, marcadores propios,
 * deshacer, la hoja de lugar (`ExploreSelection.Lugar`, D-46: se abre en el slot `placeSheet` de
 * [exploreScreen] cuando `openPlaceSheet` está activado; si no, POI/resultado de Buscar van directos
 * al planificador) y los lugares guardados en el mapa ([savedPins], petición del cliente: «los
 * marcadores y guardados deberían aparecer en el mapa»).
 */
data class ExploreUiState(
    val location: LocationFix? = null,
    val heading: Float? = null,
    val hasPermission: Boolean = false,
    val permissionAsked: Boolean = false,
    // Píldora «Ubicación desactivada»: ubicación del sistema apagada (en cuanto se sabe) o permiso denegado (tras
    // pedirlo, para no enseñarla debajo del diálogo del permiso).
    val locationOff: Boolean = false,
    val systemLocationOff: Boolean = false,
    // Primer encuadre mientras no hay puck: la última posición conocida a zoom 16 o, sin ella, España a zoom 5
    // (nunca el mapamundi).
    val initialCamera: LatLng? = null,
    val initialZoom: Double = EXPLORE_ZOOM,
    val loading: Boolean = false,
    val error: String? = null,
    // G.7: marcadores propios (D-45), siempre visibles (capa `MapMarkers.userMarkers`, G.4); el seleccionado
    // (hoja abierta o en el editor) lleva `selected = true`.
    val userMarkers: List<UserMarkerPin> = emptyList(),
    // Favoritos/Quiero ir (estrella amarilla) y Casa/Trabajo (icono propio), siempre visibles como los marcadores
    // (§6 capa 22, G.4). Que un guardado no se vea duplicado con el POI del mapa (misma capa `saved` por encima
    // de `pois` en el estilo) es cosa de `nothing-dark.json`/G.4, no de este estado: aquí solo se manda la lista.
    val savedPins: List<SavedPin> = emptyList(),
    /** Radares de la zona visible (solo con el ajuste «Radares en el mapa» y desde z11). */
    val radars: List<com.nothingmaps.core.map.RadarPin> = emptyList(),
    val selection: ExploreSelection? = null,
    // «Marcador borrado · DESHACER», 5 s (plan §4); null = sin píldora.
    val undo: UndoUi? = null,
)

/** Zoom de Explorar centrado en el usuario (brief §6: 16 en inicio). */
const val EXPLORE_ZOOM = 16.0

/** Sin ninguna ubicación (ni fix ni última conocida): España (península y Baleares; zoom 5 que pidió el tester). */
val FALLBACK_CAMERA = LatLng(40.0, -3.7)
const val FALLBACK_ZOOM = 5.0

/**
 * Hoja abierta sobre el mapa de Explorar (plan §4).
 */
sealed interface ExploreSelection {
    /** POI, resultado de Buscar o guardado tocado con `openPlaceSheet` activado (D-46, plan §2.7): la ficha la
     *  monta otra instancia dentro del slot `placeSheet` de [exploreScreen], con este [placeId] (el `Place` ya
     *  está en `InMemoryPlaceCache`, lo deja quien resuelve el toque). [position] es solo para encuadrar el mapa. */
    data class Lugar(val placeId: String, val position: LatLng) : ExploreSelection

    /** Pulsación larga: pin rojo + hoja con «Cómo llegar» / «Poner marcador» (plan §4). [address] es el nombre
     *  legible de [com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase] (`null` mientras se resuelve).
     *  [distanceLabel] ya formateado desde la última posición conocida, `null` sin fix (§4). */
    data class PuntoMarcado(
        val point: LatLng,
        val address: String?,
        val loadingAddress: Boolean,
        val distanceLabel: String? = null,
    ) : ExploreSelection

    /** Editor de un marcador (plan §4 «Poner marcador» / «Editar»): [markerId] `null` = nuevo. */
    data class EditorMarcador(
        val markerId: String?,
        val point: LatLng,
        val icon: MarkerIcon,
        val name: String,
        val address: String?,
        val saving: Boolean,
    ) : ExploreSelection

    /** Marcador ya puesto, tocado en el mapa o recién guardado desde el editor: [name]/[address] ya resueltos
     *  (el VM los saca de [com.nothingmaps.core.model.UserMarker], `name` con el "Marcador" por defecto). */
    data class Marcador(val markerId: String, val icon: MarkerIcon, val name: String, val address: String?) : ExploreSelection
}

sealed interface ExploreEvent {
    /** La cámara se ha parado en [center] a [zoom]: con el ajuste de radares, se piden los de la zona. */
    data class ViewportChanged(val center: com.nothingmaps.core.model.LatLng, val zoom: Double) : ExploreEvent
    data object SearchClicked : ExploreEvent
    data object VoiceClicked : ExploreEvent
    data object LocateClicked : ExploreEvent
    data object RoutesFabClicked : ExploreEvent
    data object RecordTabClicked : ExploreEvent       // pestaña «Rutas»: grabar recorrido libre (ya no el planificador)
    data object SavedTabClicked : ExploreEvent        // pestaña «Guardados» (índice 2, G.10) → SavedDest
    data object SettingsClicked : ExploreEvent        // avatar del buscador o pestaña «Tú» → Ajustes (§9.9)
    data class PoiClicked(val poi: MapPoi) : ExploreEvent
    data class LongPressed(val point: LatLng) : ExploreEvent
    data class PermissionResult(val granted: Boolean) : ExploreEvent

    // G.7 — marcadores propios (plan §2.7, §4)
    data class UserMarkerClicked(val id: String) : ExploreEvent
    data object PutMarkerClicked : ExploreEvent
    data class MarkerIconPicked(val icon: MarkerIcon) : ExploreEvent
    data class MarkerNameChanged(val name: String) : ExploreEvent
    data object MarkerSaveClicked : ExploreEvent
    data object MarkerEditClicked : ExploreEvent
    data object MarkerDeleteClicked : ExploreEvent
    data object UndoClicked : ExploreEvent
    data object DirectionsClicked : ExploreEvent      // «Cómo llegar» de la hoja de pulsación larga o de marcador
    data object SelectionDismissed : ExploreEvent     // atrás / cerrar la hoja abierta

    /** RESULT_PICKED_PLACE_ID al volver de Buscar (DESTINO, D-46): abre la ficha si `openPlaceSheet` está
     *  activado (el `Place` ya está en la caché, lo dejó `SearchViewModel`); si no, directo al planificador. */
    data class PlacePicked(val placeId: String) : ExploreEvent

    /** Guardado tocado en el mapa (§6 capa 22, D-46): mismo criterio que [PoiClicked]. */
    data class SavedPinClicked(val placeId: String) : ExploreEvent

    /** «Cómo llegar» de la ficha de lugar (slot `placeSheet`): el destino ya viene armado, solo hay que navegar. */
    data class PlaceSheetDirections(val dest: PlannerDest) : ExploreEvent
}

sealed interface ExploreEffect {
    data object OpenSearch : ExploreEffect
    data object OpenVoiceSearch : ExploreEffect
    data class OpenPlanner(val dest: PlannerDest) : ExploreEffect
    data object OpenRecord : ExploreEffect
    data object OpenSaved : ExploreEffect             // pestaña «Guardados» (índice 2, G.10) → SavedDest
    data object OpenSettings : ExploreEffect
}
