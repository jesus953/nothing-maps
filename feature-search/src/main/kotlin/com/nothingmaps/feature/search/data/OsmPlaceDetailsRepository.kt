package com.nothingmaps.feature.search.data

import com.nothingmaps.core.domain.place.OsmPoi
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmRef
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceDetails
import com.nothingmaps.core.model.PlaceDetailsRepository
import com.nothingmaps.core.model.PlaceKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * [PlaceDetailsRepository] con etiquetas OSM del elemento (solo OpenStreetMap: decisión del cliente).
 *
 *  - Si el lugar ya trae `osm` (resultado de Photon) se consulta `api.openstreetmap.org/api/0.6/{tipo}/{id}.json`.
 *  - Si no (POI tocado en el mapa: las teselas vectoriales no llevan el id de OSM) se busca en Photon por nombre
 *    cerca del punto y se acepta un candidato con el mismo nombre a menos de [MATCH_RADIUS_M] metros.
 *
 * Caché en memoria (últimos [CACHE_SIZE] elementos, también los «no encontrado» para no repetir peticiones) y fallo
 * silencioso: ante red caída, 404 o cualquier error devuelve `Result.failure` y la ficha se queda con lo que ya tenía.
 */
@Singleton
class OsmPlaceDetailsRepository @Inject constructor(
    private val osm: OsmApi,
    private val photon: PhotonApi,
) : PlaceDetailsRepository {

    private val tagsCache = object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?) = size > CACHE_SIZE
    }
    private val refCache = object : LinkedHashMap<String, OsmRef?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OsmRef?>?) = size > CACHE_SIZE
    }

    override suspend fun details(place: Place): Result<PlaceDetails> = runCatching {
        val ref = place.osm ?: resolveRef(place) ?: error("Sin elemento OSM para ${place.id}")
        val tags = cachedTags(ref) ?: fetchTags(ref)
        OsmTagsMapper.toDetails(place, tags)
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

    private fun cachedTags(ref: OsmRef): Map<String, String>? = synchronized(tagsCache) { tagsCache[key(ref)] }

    private suspend fun fetchTags(ref: OsmRef): Map<String, String> {
        val type = when (ref.type) {
            OsmType.NODE -> "node"
            OsmType.WAY -> "way"
            OsmType.RELATION -> "relation"
        }
        val tags = withRetry { osm.element(type, ref.id) }.elements.firstOrNull()?.tags ?: emptyMap()
        synchronized(tagsCache) { tagsCache[key(ref)] = tags }
        return tags
    }

    private suspend fun resolveRef(place: Place): OsmRef? {
        if (place.kind != PlaceKind.POI || place.name.isBlank()) return null
        synchronized(refCache) { if (refCache.containsKey(place.id)) return refCache[place.id] }
        val wanted = normalizeText(place.name)
        // Candidatos con el mismo nombre a menos de MATCH_RADIUS_M, en el orden de Photon; el segundo valor dice si
        // es una parada o estación.
        val candidates = withRetry {
            photon.search(
                query = place.name, lat = place.position.lat, lon = place.position.lon, lang = null, limit = LOOKUP_LIMIT,
                zoom = LOOKUP_ZOOM, locationBiasScale = LOOKUP_SCALE,
            )
        }.features.mapNotNull { feature ->
            val props = feature.properties
            val lon = feature.geometry.coordinates.getOrNull(0) ?: return@mapNotNull null
            val lat = feature.geometry.coordinates.getOrNull(1) ?: return@mapNotNull null
            val type = when (props.osmType) { "N" -> OsmType.NODE; "W" -> OsmType.WAY; "R" -> OsmType.RELATION; else -> null }
            val id = props.osmId
            if (type == null || id == null || props.name == null) return@mapNotNull null
            if (normalizeText(props.name) != wanted) return@mapNotNull null
            if (haversineM(place.position, LatLng(lat, lon)) > MATCH_RADIUS_M) return@mapNotNull null
            OsmRef(type, id) to OsmPoi.isTransitTag(props.osmKey, props.osmValue)
        }
        // Una parada tocada en el mapa se llama muchas veces igual que la plaza o la calle donde está (en Lisboa el
        // primer «Largo Trindade Coelho» es la plaza): se prefiere el candidato que sea una parada.
        val found = if (place.category in OsmPoi.TRANSIT_CATEGORIES) {
            (candidates.firstOrNull { it.second } ?: candidates.firstOrNull())?.first
        } else {
            candidates.firstOrNull()?.first
        }
        synchronized(refCache) { refCache[place.id] = found }
        return found
    }

    private fun key(ref: OsmRef) = "${ref.type.name}/${ref.id}"

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6_371_000.0 * atan2(sqrt(h), sqrt(1 - h.coerceAtMost(1.0)))
    }

    private companion object {
        const val CACHE_SIZE = 200
        const val MATCH_RADIUS_M = 120.0
        const val LOOKUP_LIMIT = 8
        const val LOOKUP_ZOOM = 17
        const val LOOKUP_SCALE = 0.2
    }
}
