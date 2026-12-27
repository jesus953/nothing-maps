package com.nothingmaps.core.map

import androidx.compose.runtime.Immutable
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TravelMode

/** Rol visual de una ruta en el mapa (brief §5): la principal en color, la alternativa en `g36` debajo. */
enum class RouteRole { PRINCIPAL, ALTERNATIVA }

/**
 * Una ruta a pintar en [NothingMap]. `traveledM`, si no es nulo, recorta la geometria en el punto
 * proyectado del usuario (brief §5, "tramo ya recorrido"): solo tiene sentido en la ruta [RouteRole.PRINCIPAL]
 * durante la navegacion guiada.
 */
@Immutable
data class RouteDisplay(
    val id: String,
    val mode: TravelMode,
    val geometry: List<LatLng>,
    val role: RouteRole,
    val traveledM: Double? = null,
    val bubble: String? = null, // «3 min»
    /**
     * Tramo en vehículo de una ruta en transporte público (planificador): color de su línea (ARGB). Con él, el tramo
     * se pinta continuo de ese color (capas `route-linea-*`, sin recorrido ni burbuja) con un punto de parada en cada
     * extremo, y [mode] no cuenta para el color. null = ruta normal (coche, a pie, bici).
     */
    val lineColorArgb: Int? = null,
)

/**
 * Marcadores superpuestos al mapa (brief §7.3). Todo opcional: cada pantalla activa lo que necesita. [origin] es un
 * punto de salida fijo (resumen de fin de ruta): se pinta como el disco del marcador de ubicación, sin halo ni cono
 * (brief §5: «el origen se marca con el marcador de ubicación»), y no se mueve con el bucle del puck.
 * [userMarkers]: marcadores propios (D-45), en Explorar y el planificador, no en navegación. [savedPins]: lugares
 * guardados (§6 capa 22: disco negro y estrella amarilla; Casa y Trabajo con su icono).
 */
@Immutable
data class MapMarkers(
    val puck: PuckMarker? = null,
    val navArrow: NavArrowMarker? = null,
    val destination: LatLng? = null,
    val destinationDraggable: Boolean = false,
    val resultPins: List<ResultPin> = emptyList(),
    val marked: LatLng? = null,
    val origin: LatLng? = null,
    val userMarkers: List<UserMarkerPin> = emptyList(),
    val savedPins: List<SavedPin> = emptyList(),
    /** Radares (F10): en navegación en coche siempre; en Explorar solo con el ajuste «Radares en el mapa». */
    val radars: List<RadarPin> = emptyList(),
)

/** Radar en el mapa: icono `radar` sobre disco `g20` con aro amarillo (boceto F10-A). */
data class RadarPin(val position: LatLng)

/**
 * Marcador propio en el mapa (D-45): disco `negro` con aro `g95` e icono `g95` (sprite `mk-<iconKey>`); el
 * seleccionado, invertido (disco `g95`, icono `negro`). [iconKey] = `MarkerIcon.key` (una key desconocida se pinta
 * como `punto`). [label]: nombre bajo el disco desde z14 (null = sin nombre).
 */
data class UserMarkerPin(
    val id: String,
    val position: LatLng,
    val iconKey: String,
    val label: String?,
    val selected: Boolean = false,
)

enum class SavedPinKind { FAVORITO, CASA, TRABAJO }

/** Lugar guardado en el mapa (§6 capa 22): [placeId] es el que llega a `onSavedPlaceClick`. */
data class SavedPin(val placeId: String, val position: LatLng, val name: String?, val kind: SavedPinKind)

/**
 * Ubicacion actual (halo de precision + cono de rumbo si hay brujula). `speedMps`/`courseDeg` son la velocidad y
 * el rumbo de marcha del fix (`LocationFix.speedMps`/`bearingDeg`): opcionales; si llegan, el puck se extrapola
 * entre fixes para no ir un segundo por detras (sin ellos se estima con los dos ultimos fixes).
 */
data class PuckMarker(
    val position: LatLng,
    val accuracyM: Float,
    val headingDeg: Float?,
    val speedMps: Float? = null,
    val courseDeg: Float? = null,
)

/**
 * Flecha de navegacion en coche (rumbo arriba: siempre apunta hacia arriba). `bearingDeg` es tambien el rumbo de
 * marcha con el que se extrapola a `speedMps` (opcional: sin ella se estima con los dos ultimos fixes).
 */
data class NavArrowMarker(val position: LatLng, val bearingDeg: Float, val speedMps: Float? = null)

/** Pin de un resultado de busqueda/categoria sobre el mapa. */
data class ResultPin(val placeId: String, val position: LatLng, val category: PoiCategory)

/** POI tocado en el mapa (`queryRenderedFeatures` sobre las capas `pois`/`pois-destacados`). */
data class MapPoi(
    val name: String,
    val position: LatLng,
    val osmClass: String,
    val osmSubclass: String?,
    val category: PoiCategory?,
)

/**
 * Modo de seguimiento de camara. `focalY` es la fraccion de la altura del viewport (0 = arriba,
 * 1 = abajo) donde debe quedar el punto de la camara: en navegacion rumbo-arriba se deja al 70 %
 * (§ "Qué hacer" 1) para que se vea mas via por delante.
 */
sealed interface FollowMode {
    data object Ninguno : FollowMode
    data class NorteArriba(val zoom: Double) : FollowMode
    data class RumboArriba(val zoom: Double, val pitch: Double, val focalY: Float = 0.70f) : FollowMode
}

/** Estado actual de camara expuesto por [NothingMapState.camera]. */
data class CameraSnapshot(val target: LatLng, val zoom: Double, val bearing: Float, val pitch: Double)
