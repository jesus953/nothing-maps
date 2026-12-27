package com.nothingmaps.core.model

import java.time.LocalTime

enum class PoiCategory { CASTILLO, PARKING, IGLESIA, AYUNTAMIENTO, MUSEO, CAFE, MERCADO, FARMACIA,
    GASOLINERA, BUS, SALUD, PLAYA, RESTAURANTE, SUPER, COLEGIO, MIRADOR, PARQUE,
    /** Transporte público (27-dic): con SVG, drawable y sprite propios, como los de arriba. Room guarda el nombre. */
    METRO, TREN, TRANVIA, FERRY, TELEFERICO,
    /** Negocios y emblemáticos añadidos con la búsqueda de OSM: sin SVG/sprite propio, reutilizan uno existente
     *  (`NIcons.poi` y `styleKey` del mapa). */
    BAR, TIENDA, BANCO, HOTEL, MONUMENTO,
    OTRO }
    // nombre en minúsculas = iconos/poi/*.svg = drawable ic_poi_* = sprite poi-* (salvo BAR…MONUMENTO y OTRO)

enum class PlaceKind { POI, DIRECCION, CALLE, BARRIO, LOCALIDAD, PUNTO_MARCADO }
enum class OsmType { NODE, WAY, RELATION }
data class OsmRef(val type: OsmType, val id: Long)

data class Place(
    val id: String,                      // "osm:N123" | "osm:W45" | "geo:40.41690,-3.70350"
    val name: String,
    val position: LatLng,
    val kind: PlaceKind,
    val category: PoiCategory? = null,
    val categoryLabel: String? = null,   // «Restaurante», «Monumento»
    val address: String? = null,         // «Cuesta del Castillo, s/n»
    val locality: String? = null,        // «Villamar»
    val osm: OsmRef? = null,
)

/**
 * «Abierto · Cierra a las 20:00». [nextChange] es la hora del próximo cambio (cierre si [isOpen], apertura si no);
 * [nextChangeDay] es `null` si ocurre hoy, [java.time.DayOfWeek] del día si es otro (`tomorrow` = mañana).
 */
data class OpenState(
    val isOpen: Boolean,
    val nextChange: LocalTime?,
    val nextChangeDay: java.time.DayOfWeek? = null,
    val nextChangeTomorrow: Boolean = false,
)
/** Accesibilidad en silla de ruedas (`wheelchair=*` de OSM). */
enum class WheelchairAccess { SI, PARCIAL, NO }

/**
 * Datos de la ficha tomados de las etiquetas OSM del elemento (Photon no las trae; ver `OsmPlaceDetailsRepository`).
 * Todo lo que no figura en OSM es `null`: la ficha omite la fila (§14). [openState] se deja `null` aquí (depende de
 * la hora): se calcula al pintar con `OpeningHours.parse(openingHoursRaw)?.stateAt(ahora)`.
 */
data class PlaceDetails(
    val place: Place,
    val openingHoursRaw: String? = null, val openState: OpenState? = null,
    val phone: String? = null, val website: String? = null,
    val elevationM: Int? = null,
    val highlight: String? = null,          // «SIGLO XIII» (start_date / heritage)
    val chips: List<String> = emptyList(),  // «Monumento», «Mirador» (la UI los pasa a mayúsculas)
    val parking: String? = null,            // «Aparcamiento gratuito · 40 plazas» si hay datos
    /** Categoría en español afinada con las etiquetas («Peluquería», «Mezquita»); `null` = la del [place]. */
    val categoryLabel: String? = null,
    /** Dirección compuesta con `addr:*` («Calle Mayor, 12 · 28013 Madrid»). */
    val address: String? = null,
    val cuisine: String? = null,            // «Española · Tapas»
    val wheelchair: WheelchairAccess? = null,
    val description: String? = null,
    val wikipediaUrl: String? = null,
)
