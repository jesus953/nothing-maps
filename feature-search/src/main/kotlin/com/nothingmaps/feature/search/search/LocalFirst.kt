package com.nothingmaps.feature.search.search

import com.nothingmaps.core.domain.saved.TextMatch
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.UserMarker
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Resultado local de Buscar (G.9, §9.2): un guardado (estrella o Casa/Trabajo) o un marcador propio. */
internal sealed interface LocalHit {
    val place: Place
}

internal data class SavedHit(override val place: Place, val special: SpecialPlace?) : LocalHit

internal data class MarkerHit(val marker: UserMarker, override val place: Place) : LocalHit

/**
 * Lógica pura de «guardados y marcadores primero» (plan-guardados §2.7, G.9): como mucho [MAX_LOCAL] resultados
 * locales arriba y, debajo, los de Photon sin repetir un sitio ya mostrado (mismo id, o a menos de [SAME_PLACE_M]
 * y con el mismo nombre normalizado: el POI del mapa «geo:» frente al mismo sitio de Photon «osm:»).
 */
internal object LocalFirst {
    const val MAX_LOCAL = 3
    const val SAME_PLACE_M = 15.0

    /** Los que empiezan por la búsqueda van antes; a igualdad, guardados antes que marcadores (orden estable). */
    fun pickLocal(saved: List<SavedHit>, markers: List<MarkerHit>, query: String): List<LocalHit> {
        val q = TextMatch.normalize(query)
        val all: List<LocalHit> = saved + markers
        return all
            .sortedBy { if (TextMatch.normalize(it.place.name).startsWith(q)) 0 else 1 }
            .take(MAX_LOCAL)
    }

    fun samePlace(a: Place, b: Place): Boolean =
        a.id == b.id ||
            (haversineM(a.position, b.position) < SAME_PLACE_M && TextMatch.normalize(a.name) == TextMatch.normalize(b.name))

    /** Photon sin los sitios ya mostrados arriba. */
    fun dedupeRemote(remote: List<SearchResult>, shown: List<LocalHit>): List<SearchResult> =
        remote.filter { r -> shown.none { samePlace(it.place, r.place) } }

    fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - min(1.0, h)))
    }

    /**
     * Tramo resaltado del título (§9.2: la parte buscada en `g95`, el resto en `g57`). Sin tildes ni mayúsculas
     * («cafe» resalta «Café»): el plegado se hace carácter a carácter para que los índices sigan valiendo en el
     * título original. Prefiere un comienzo de palabra; si no, cualquier posición.
     */
    fun matchRanges(title: String, query: String): List<IntRange> {
        val q = TextMatch.normalize(query)
        if (q.isEmpty()) return emptyList()
        val folded = buildString(title.length) {
            title.forEach { c -> append(TextMatch.normalize(c.toString()).firstOrNull() ?: c.lowercaseChar()) }
        }
        val wordStart = (0..folded.length - q.length).firstOrNull { i ->
            folded.startsWith(q, i) && (i == 0 || !folded[i - 1].isLetterOrDigit())
        }
        val idx = wordStart ?: folded.indexOf(q)
        return if (idx < 0) emptyList() else listOf(idx until idx + q.length)
    }

    private const val EARTH_RADIUS_M = 6_371_000.0
}
