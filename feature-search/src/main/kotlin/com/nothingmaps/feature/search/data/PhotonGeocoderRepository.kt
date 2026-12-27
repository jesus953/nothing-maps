package com.nothingmaps.feature.search.data

import com.nothingmaps.core.domain.place.OsmPoi
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmRef
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SearchSource
import javax.inject.Inject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

/**
 * `GeocoderRepository` sobre Photon (brief SS2, D-26, T3.3): `lang=es` con reintento sin `lang` si el servidor lo
 * rechaza (algunas instancias publicas solo admiten `default/de/en/fr`), sesgo por `lat/lon`, `reverse`, y mapeo
 * OSM `osm_key`/`osm_value` -> `PoiCategory` con etiqueta en espanol ([OsmPoi]).
 *
 * Busqueda de negocios y emblematicos (solo OpenStreetMap):
 *  - Sesgo de Photon `zoom=14` + `location_bias_scale=0.2` (comprobado contra photon.komoot.io desde un pueblo: con
 *    `zoom` 16 o escala >= 0.5 ganan coincidencias flojas lejanas o cercanas segun el caso; 14/0.2 deja primero la
 *    iglesia del pueblo al buscar «iglesia»). Se piden 20 resultados y se recorta tras reordenar.
 *  - Localidad en la consulta («puerta de toledo», «movistar toledo»): se deduce de los `city`/`district` de los propios
 *    resultados y se lanza una segunda busqueda con el resto del texto sesgada a esa localidad.
 *  - Palabra generica de categoria («iglesia», «farmacia», «bar»): si no encabeza ya un lugar de ese tipo, se pide
 *    tambien con `osm_tag`; los resultados de ese tipo van antes que calles y paradas.
 */
class PhotonGeocoderRepository @Inject constructor(
    private val api: PhotonApi,
) : GeocoderRepository {

    /** Un resultado de Photon con sus propiedades crudas, que solo se necesitan para reordenar. */
    private class Hit(val result: SearchResult, val props: PhotonProperties) {
        val facts: ResultFacts = ResultFacts(
            kind = result.place.kind,
            name = result.place.name,
            position = result.place.position,
            localities = listOfNotNull(props.city, props.district),
        )
    }

    override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> = runCatching {
        val text = query.trim()
        val analysis = SearchQueryAnalysis(text)
        val main = fetch(text, bias = near, near = near, osmTag = null)

        val locality = analysis.findLocality(main.map { it.facts })
        val rest = locality?.let { analysis.withoutLocality(it) }.orEmpty()
        val category = analysis.categoryOf(if (locality != null) rest else text)

        val extras: List<Hit> = when {
            locality != null && rest.isNotBlank() ->
                // Solo lo que cae en la localidad: el sesgo de Photon es blando y trae «Puertas» de media España.
                optional { fetch(rest, bias = locality.position, near = near, osmTag = category?.osmTag) }
                    .filter { haversineM(locality.position, it.result.place.position) <= LOCALITY_RADIUS_M }
            category != null && main.take(TOP_FOR_CATEGORY).none { category.accepts(it.props.osmKey, it.props.osmValue) } ->
                optional { fetch(category.word, bias = near, near = near, osmTag = category.osmTag) }
            else -> emptyList()
        }
        rank(
            hits = (extras + main).distinctBy { it.result.place.id },
            center = locality?.position ?: near,
            analysis = analysis,
            category = category,
            locality = locality,
        ).take(limit)
    }

    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int): Result<List<SearchResult>> = runCatching {
        // Primero el reverse con la clase OSM y un radio (15 km y, si no hay nada, 50): trae las más cercanas
        // aunque se llamen «SUIMASA» o «BP». Si falla o no hay nada, la búsqueda de antes: `api/` exige `q`
        // (con solo `osm_tag` responde 400) y se usa la palabra de la categoría, que empareja por nombre.
        val tag = osmTagFor(category.poi)
        val nearest = optional { nearestByTag(tag, near, limit, REVERSE_RADIUS_KM) }
            .ifEmpty { optional { nearestByTag(tag, near, limit, REVERSE_RADIUS_WIDE_KM) } }
        val hits = nearest.ifEmpty { fetch(searchWordFor(category.poi), bias = near, near = near, osmTag = tag) }
        rankByProximity(hits.map { it.result }, near).take(limit)
    }

    private suspend fun nearestByTag(tag: String?, near: LatLng, limit: Int, radiusKm: Int): List<Hit> {
        if (tag == null) return emptyList()
        val response = withRetry { api.reverse(near.lat, near.lon, osmTag = tag, limit = limit, radiusKm = radiusKm) }
        return response.features.filter { it.properties.name != null }.map { Hit(toSearchResult(it, near), it.properties) }
    }

    override suspend fun reverse(point: LatLng): Result<Place?> = runCatching {
        withRetry { api.reverse(point.lat, point.lon) }.features.firstOrNull()?.let { toPlace(it) }
    }

    // ---- Peticiones -------------------------------------------------------------------------------------

    private suspend fun fetch(query: String, bias: LatLng?, near: LatLng?, osmTag: String?): List<Hit> {
        val response = callWithLangFallback { lang ->
            withRetry {
                api.search(
                    query = query,
                    lat = bias?.lat,
                    lon = bias?.lon,
                    lang = lang,
                    limit = FETCH_LIMIT,
                    osmTag = osmTag,
                    zoom = if (bias != null) BIAS_ZOOM else null,
                    locationBiasScale = if (bias != null) BIAS_SCALE else null,
                )
            }
        }
        return response.features.map { Hit(toSearchResult(it, near), it.properties) }
    }

    /** La segunda busqueda mejora, no condiciona: si falla se sigue con lo que ya hay (salvo cancelacion). */
    private suspend fun optional(block: suspend () -> List<Hit>): List<Hit> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    /** D-26: si el servidor rechaza `lang=es` (HTTP 400, p. ej. "Language is not supported"), reintenta sin `lang`. */
    // El Photon público no admite `es` (solo default/de/en/fr/it) y responde 400 en ~1,4 s: sin recordarlo,
    // cada búsqueda pagaba dos peticiones. Tras el primer rechazo ya no se envía `lang`.
    // Idioma por interfaz (comprobado contra photon.komoot.io, dic-2026: «Supported are: default, de, en, fr»):
    // español → `es` (con este mismo reintento), inglés → `en` (admitido), portugués → sin `lang` (con `pt` da 400).
    @Volatile private var langEsRejected = false
    @Volatile private var langEnRejected = false

    private suspend fun callWithLangFallback(block: suspend (String?) -> PhotonFeatureCollection): PhotonFeatureCollection {
        val lang = when (Lang.current) {
            Lang.ES -> LANG_ES.takeUnless { langEsRejected }
            Lang.EN -> LANG_EN.takeUnless { langEnRejected }
            Lang.PT, Lang.PT_PT -> null
        } ?: return block(null)
        return try {
            block(lang)
        } catch (e: HttpException) {
            if (e.code() != 400) throw e
            if (lang == LANG_ES) langEsRejected = true else langEnRejected = true
            block(null)
        }
    }

    // ---- Orden ------------------------------------------------------------------------------------------

    /**
     * Puntua cada resultado: posicion en la lista (los de la segunda busqueda van delante) + 1 por cada 20 km al
     * centro de interes (la localidad pedida o la posicion del usuario), con bonus para lo que es del tipo pedido o
     * de la localidad mencionada y penalizacion para calles/paradas cuando la consulta es un negocio o una categoria.
     */
    private fun rank(
        hits: List<Hit>,
        center: LatLng?,
        analysis: SearchQueryAnalysis,
        category: CategoryQuery?,
        locality: Locality?,
    ): List<SearchResult> {
        if (hits.size <= 1) return hits.map { it.result }
        val localityName = locality?.name
        return hits.withIndex().sortedBy { (index, hit) ->
            val place = hit.result.place
            var score = index.toDouble()
            if (center != null) score += haversineM(center, place.position) / DISTANCE_PENALTY_SCALE_M
            if (category != null) {
                score += when {
                    category.accepts(hit.props.osmKey, hit.props.osmValue) -> -6.0
                    place.kind != PlaceKind.POI || place.category in OsmPoi.TRANSIT_CATEGORIES -> 12.0
                    else -> 0.0
                }
            } else if (!analysis.looksLikeStreet && place.kind == PlaceKind.CALLE) {
                score += 3.0
            }
            if (localityName != null && hit.facts.localities.any { normalizeText(it) == localityName }) score -= 4.0
            score
        }.map { it.value.result }
    }

    /**
     * Photon puntúa por relevancia de texto y apenas por cercanía (T7.2): buscando "Ayuntamiento" cerca de
     * un pueblo devolvía antes el de la capital de provincia, a 62 km. Se reordena con score = posición en Photon + penalización
     * por distancia, así que un resultado igual de bueno pero más lejano baja en la lista sin desaparecer.
     */
    private fun rankByProximity(results: List<SearchResult>, near: LatLng?): List<SearchResult> {
        if (near == null || results.size <= 1) return results
        return results.withIndex()
            .sortedBy { (index, result) -> index + (result.distanceM ?: 0.0) / DISTANCE_PENALTY_SCALE_M }
            .map { it.value }
    }

    // ---- Mapeo ------------------------------------------------------------------------------------------

    private fun toSearchResult(feature: PhotonFeature, near: LatLng?): SearchResult {
        val place = toPlace(feature)
        val distanceM = near?.let { haversineM(it, place.position) }
        return SearchResult(place, distanceM, SearchSource.REMOTO)
    }

    private fun toPlace(feature: PhotonFeature): Place {
        val props = feature.properties
        val lon = feature.geometry.coordinates.getOrElse(0) { 0.0 }
        val lat = feature.geometry.coordinates.getOrElse(1) { 0.0 }
        val position = LatLng(lat, lon)
        val osmRef = osmRef(props.osmType, props.osmId)
        val id = if (props.osmType != null && props.osmId != null) {
            "osm:${props.osmType}${props.osmId}"
        } else {
            "geo:%.5f,%.5f".format(lat, lon)
        }
        val category = OsmPoi.categoryFor(props.osmKey, props.osmValue)
        val kind = kindFor(props, category)
        val isPoi = kind == PlaceKind.POI
        return Place(
            id = id,
            name = props.name ?: fallbackName(props),
            position = position,
            kind = kind,
            category = if (isPoi) category else null,
            categoryLabel = if (isPoi) OsmPoi.labelFor(props.osmKey, props.osmValue, category) else null,
            address = buildAddress(props),
            locality = props.city ?: props.district ?: props.county,
            osm = osmRef,
        )
    }

    private fun kindFor(props: PhotonProperties, category: PoiCategory): PlaceKind = when {
        isPoiHit(props, category) && props.name != null -> PlaceKind.POI
        props.type == "street" -> PlaceKind.CALLE
        props.type == "district" -> PlaceKind.BARRIO
        props.osmKey == "place" && props.osmValue in NEIGHBOURHOOD_VALUES -> PlaceKind.BARRIO
        props.osmKey == "place" || props.type in LOCALITY_TYPES -> PlaceKind.LOCALIDAD
        props.housenumber != null -> PlaceKind.DIRECCION
        props.name != null -> PlaceKind.POI
        else -> PlaceKind.DIRECCION
    }

    /** Claves de POI de OSM, más edificios de culto/castillos y paradas, que Photon trae como `building`/`highway`. */
    private fun isPoiHit(props: PhotonProperties, category: PoiCategory): Boolean =
        OsmPoi.isPoi(props.osmKey, props.osmValue) ||
            // Paradas y estaciones (`highway=bus_stop`, `railway=station`…): la clave entera trae vías y carreteras.
            (props.osmKey == "building" || props.osmKey == "highway" || props.osmKey == "railway" ||
                props.osmKey == "aerialway") && category != PoiCategory.OTRO

    private fun buildAddress(props: PhotonProperties): String? {
        val street = props.street ?: return null
        return if (props.housenumber != null) "$street, ${props.housenumber}" else "$street, s/n"
    }

    private fun fallbackName(props: PhotonProperties): String =
        props.street ?: props.city ?: props.county ?: props.country ?: tr(es = "Sin nombre", en = "Unnamed", pt = "Sem nome")

    private fun osmRef(type: String?, id: Long?): OsmRef? {
        if (type == null || id == null) return null
        val osmType = when (type) {
            "N" -> OsmType.NODE
            "W" -> OsmType.WAY
            "R" -> OsmType.RELATION
            else -> return null
        }
        return OsmRef(osmType, id)
    }

    private fun osmTagFor(poi: PoiCategory): String = when (poi) {
        PoiCategory.RESTAURANTE -> "amenity:restaurant"
        PoiCategory.CAFE -> "amenity:cafe"
        PoiCategory.GASOLINERA -> "amenity:fuel"
        PoiCategory.FARMACIA -> "amenity:pharmacy"
        PoiCategory.PARKING -> "amenity:parking"
        PoiCategory.SUPER -> "shop:supermarket"
        PoiCategory.SALUD -> "amenity:hospital"
        PoiCategory.PLAYA -> "natural:beach"
        else -> "amenity:${poi.name.lowercase()}"
    }

    private fun searchWordFor(poi: PoiCategory): String = when (poi) {
        PoiCategory.RESTAURANTE -> "restaurante"
        PoiCategory.CAFE -> "cafeteria"
        PoiCategory.GASOLINERA -> "gasolinera"
        PoiCategory.FARMACIA -> "farmacia"
        PoiCategory.PARKING -> "aparcamiento"
        PoiCategory.SUPER -> "supermercado"
        PoiCategory.SALUD -> "hospital"
        PoiCategory.PLAYA -> "playa"
        else -> OsmPoi.defaultLabel(poi).lowercase()
    }

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val r = 6_371_000.0
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h.coerceAtMost(1.0)))
    }

    private companion object {
        const val LANG_ES = "es"
        const val LANG_EN = "en"
        // 20 km de distancia "cuestan" tanto como bajar una posición en el orden de Photon.
        const val DISTANCE_PENALTY_SCALE_M = 20_000.0
        const val FETCH_LIMIT = 20
        // Categorías «más cercana»: radio del reverse de Photon (km) y el ampliado si no hay nada.
        const val REVERSE_RADIUS_KM = 15
        const val REVERSE_RADIUS_WIDE_KM = 50
        // Radio alrededor de la localidad mencionada en el que valen los resultados de la segunda búsqueda.
        const val LOCALITY_RADIUS_M = 15_000.0
        const val BIAS_ZOOM = 14
        const val BIAS_SCALE = 0.2
        const val TOP_FOR_CATEGORY = 3
        val NEIGHBOURHOOD_VALUES = setOf("suburb", "neighbourhood", "quarter")
        val LOCALITY_TYPES = setOf("city", "state", "country")
    }
}
