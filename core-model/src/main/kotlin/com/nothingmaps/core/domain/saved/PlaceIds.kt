package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.model.LatLng
import java.util.Locale

/**
 * Ids sintéticos de lugares que no vienen de Photon/Nominatim (D-44, D-45): un punto tocado en el mapa
 * («geo:lat,lon») o un marcador propio («mk:<uuid>», ver [com.nothingmaps.core.model.UserMarker.placeId]).
 */
object PlaceIds {
    private const val GEO_PREFIX = "geo:"
    private const val MARKER_PREFIX = "mk:"

    /** "geo:40.41690,-3.70350" (5 decimales, [Locale.ROOT] para que el punto decimal no dependa del idioma del sistema). */
    fun geo(p: LatLng): String = GEO_PREFIX + String.format(Locale.ROOT, "%.5f,%.5f", p.lat, p.lon)

    fun isMarker(placeId: String): Boolean = placeId.startsWith(MARKER_PREFIX)

    /** El uuid de un `placeId` de marcador, o null si [placeId] no es uno. */
    fun markerId(placeId: String): String? = if (isMarker(placeId)) placeId.removePrefix(MARKER_PREFIX) else null
}
