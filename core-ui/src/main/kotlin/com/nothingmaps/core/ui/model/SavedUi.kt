package com.nothingmaps.core.ui.model

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.icons.NIcons

/**
 * Tipos `…Ui` de la pantalla Guardados (plan-guardados.md §2.7): el VM (`SavedViewModel`, G.8) ya entrega los textos
 * formateados (`FormatUseCase`); los componentes de `components/saved/` (G.5) no formatean números ni distancias.
 */

/** Píldora de `SavedTabsRow` (brief §9.8): nombre + contador en mono; la selección la decide `SavedUiState.selected`.
 *  [icon] es opcional (Favoritos `estrella`, Quiero ir `bandera`, Rutas `ruta`, Marcadores `marcador`, D-45); las
 *  listas propias no llevan icono en la maqueta 10, de ahí el valor por defecto `null`. */
data class SavedTabUi(val label: String, val count: Int, val icon: Int? = null)

/** Tarjeta de Casa/Trabajo arriba de Favoritos (brief §9.8): solo se pinta si esa especial está definida. */
data class SpecialCardUi(
    val kind: SpecialPlace,
    val placeId: String,
    val name: String,
    val address: String?,
    /** «7 MIN» ya formateado (`FormatUseCase.duration`); `null` = sin ruta, la etiqueta se oculta (§14). */
    val timeLabel: String?,
    /** Modo de [timeLabel] (brief §9.8: icono del modo junto al tiempo). */
    val timeMode: TravelMode? = null,
    /** Centro de la miniatura del mapa (D-48); `null` (Preview, galería) = recuadro sustituto. */
    val position: LatLng? = null,
)

/** Tarjeta 112 dp de un lugar guardado (brief §9.8): miniatura (slot aparte, D-48), icono+nombre, dirección, «N MIN» + «FAV». */
data class SavedPlaceCardUi(
    val placeId: String,
    val position: LatLng,
    val name: String,
    val address: String?,
    val category: PoiCategory?,
    /** Igual que [SpecialCardUi.timeLabel]. */
    val timeLabel: String?,
    val isFavorite: Boolean,
    /** Modo del [timeLabel] («7 MIN» con icono del modo, brief §9.8); `null` junto con [timeLabel] = sin ruta. */
    val timeMode: TravelMode? = null,
)

/** Fila de la pestaña «Marcadores» (brief §9.8, D-45): icono del marcador en disco, nombre o «Marcador», dirección. */
data class MarkerRowUi(val id: String, val icon: MarkerIcon, val name: String, val address: String?)

/** Fila de «RUTAS GUARDADAS» / «HISTORIAL» (brief §9.8): «6,4 km · 28 min · +40 m» ya formateado. */
data class SavedRouteRowUi(val tripId: String, val mode: TravelMode, val title: String, val statsLabel: String)

// ---- G.5 (plan §2.7, §4): píldora de deshacer y hoja «Guardar en» ---------------------------------------------

/** Píldora con acción (plan §4): «Marcador borrado · DESHACER» (5 s) y «Guardado en Favoritos · CAMBIAR» (4 s)
 *  son la misma forma con textos distintos; la coincide con `SavedUiState`/`ExploreUiState.undo` (plan §2.7). */
data class UndoUi(val message: String, val actionLabel: String)

/** Fila de `SaveToListSheet`: una lista propia, Favoritos o Quiero ir con su estado de marcado (check `g95`). */
data class SaveListRowUi(val id: Long, val name: String, val checked: Boolean)

/** Hoja «Guardar en» (plan §4: Casa, Trabajo, Favoritos, Quiero ir, listas propias con check, «+ Nueva lista»). */
data class SaveTargetsUi(val lists: List<SaveListRowUi>, val homeChecked: Boolean, val workChecked: Boolean)

// ---- Iconos derivados (no hay un mapeo así en `NIcons.kt` todavía; se añade aquí para no tocar un fichero
// fuera de este encargo) ------------------------------------------------------------------------------------

/** Icono del modo de viaje (§7.6/§9.8). */
fun travelModeIcon(mode: TravelMode): Int = when (mode) {
    TravelMode.COCHE -> NIcons.coche
    TravelMode.PIE -> NIcons.pie
    TravelMode.BICI -> NIcons.bici
}

/** Icono de un guardado especial (brief §9.8: «Casa» y «Trabajo» con icono `casa`/`marcador`). */
fun specialPlaceIcon(kind: SpecialPlace): Int = when (kind) {
    SpecialPlace.CASA -> NIcons.casa
    SpecialPlace.TRABAJO -> NIcons.marcador
}

/** Icono de categoría para [SavedPlaceCardUi] (mismo criterio que [NIcons.poi]); sin categoría (marcador
 *  guardado a mano, resultado sin POI…) cae al icono genérico `marcador`. */
fun savedPlaceIcon(category: PoiCategory?): Int = category?.let { NIcons.poi(it) } ?: NIcons.marcador
