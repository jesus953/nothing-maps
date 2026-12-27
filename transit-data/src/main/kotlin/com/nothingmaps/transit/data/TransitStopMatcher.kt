package com.nothingmaps.transit.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitStopQuery
import java.text.Normalizer

/** Una parada de `map/stops`, ya sin el duplicado del otro feed. */
internal data class StopCandidate(
    val stopId: String,
    val parentId: String?,
    val name: String,
    val position: LatLng,
    val modes: Set<String>,
)

/** Con qué se pregunta a Transitous por la parada del mapa. */
internal sealed interface StopMatch {
    val isStation: Boolean

    /** Casada con una parada del proveedor: se pregunta por su id (MOTIS suma el padre, los hijos y los de igual nombre). */
    data class ById(val stopId: String, val anchor: LatLng, override val isStation: Boolean) : StopMatch

    /** Plan B: no hay candidata (o `map/stops` falló): se pregunta por las paradas alrededor del punto. */
    data class ByCenter(val center: LatLng, val radiusM: Int, val exactRadius: Boolean, override val isStation: Boolean) : StopMatch
}

/**
 * Casa la parada que pinta el mapa (posición, nombre y categoría) con la de Transitous (`3-propuesta.md` §3.2).
 * No se fía del nombre (OSM dice «Federico García Lorca, 47» y el feed «Federico Garcia Lorca. 47-Al»): manda la
 * posición, filtra el modo y usa el nombre para desempatar. Puro: se prueba con respuestas grabadas.
 */
internal object TransitStopMatcher {

    enum class Kind { PARADA, ESTACION }

    private val RAIL = setOf("RAIL", "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "SUBURBAN")

    /** Parada suelta (autobús, tranvía: una por acera) o estación (andenes agrupados). null = no es transporte. */
    fun kind(category: PoiCategory): Kind? = when (category) {
        PoiCategory.BUS, PoiCategory.TRANVIA -> Kind.PARADA
        PoiCategory.METRO, PoiCategory.TREN, PoiCategory.FERRY, PoiCategory.TELEFERICO -> Kind.ESTACION
        else -> null
    }

    /** Modos MOTIS de las paradas que pueden corresponder a esa categoría del mapa. */
    fun motisModes(category: PoiCategory): Set<String> = when (category) {
        PoiCategory.BUS -> setOf("BUS", "COACH")
        PoiCategory.TRANVIA -> setOf("TRAM")
        PoiCategory.METRO -> setOf("SUBWAY", "METRO")
        PoiCategory.TREN -> RAIL
        PoiCategory.FERRY -> setOf("FERRY")
        PoiCategory.TELEFERICO -> setOf("AERIAL_LIFT", "AREAL_LIFT", "FUNICULAR", "CABLE_CAR")
        else -> emptySet()
    }

    /** Modos propios que van primero en la lista de líneas (en un tranvía, los tranvías; luego el resto). */
    fun preferredModes(category: PoiCategory): List<TransitMode> = when (category) {
        PoiCategory.BUS -> listOf(TransitMode.BUS, TransitMode.AUTOCAR)
        PoiCategory.TRANVIA -> listOf(TransitMode.TRANVIA)
        PoiCategory.METRO -> listOf(TransitMode.METRO)
        PoiCategory.TREN -> listOf(TransitMode.TREN)
        PoiCategory.FERRY -> listOf(TransitMode.FERRY)
        PoiCategory.TELEFERICO -> listOf(TransitMode.TELEFERICO)
        else -> emptyList()
    }

    /**
     * Filtro `mode` de `stoptimes` en una estación: en la de tren, solo trenes (si no, los tranvías y el metro de la
     * misma estación tapan todas las salidas). `RAIL` no vale: MOTIS lo expande incluyendo el metro.
     * null = sin filtro (paradas sueltas: en la de tranvía también paran autobuses y se enseñan).
     */
    fun stoptimesModes(category: PoiCategory): String? = when (category) {
        PoiCategory.METRO -> "SUBWAY"
        PoiCategory.TREN -> "HIGHSPEED_RAIL,LONG_DISTANCE,NIGHT_RAIL,REGIONAL_RAIL,SUBURBAN"
        PoiCategory.FERRY -> "FERRY"
        PoiCategory.TELEFERICO -> "AERIAL_LIFT,FUNICULAR"
        else -> null
    }

    /** Medio lado del recuadro de `map/stops`: 80 m en una parada, 300 m en una estación. */
    fun searchRadiusM(kind: Kind): Int = if (kind == Kind.PARADA) 80 else 300

    /** Plan B por centro y radio (sin candidata o `map/stops` caído). */
    fun fallback(query: TransitStopQuery, kind: Kind): StopMatch.ByCenter = when (kind) {
        Kind.PARADA -> StopMatch.ByCenter(query.position, radiusM = 35, exactRadius = true, isStation = false)
        Kind.ESTACION -> StopMatch.ByCenter(query.position, radiusM = 150, exactRadius = false, isStation = true)
    }

    // ---- candidatas ----

    /** Parte local del id: «at-PTA-Eastern-Region-Flex-2027_at:49:1091:0:8» → «at:49:1091:0:8». */
    fun localId(stopId: String): String = stopId.substringAfter('_', stopId)

    /**
     * `map/stops` → candidatas, sin la copia del otro feed: la MISMA parada sale de «…Flex-2026» y «…Flex-2027»
     * con el mismo id local, el mismo nombre y a pocos metros. Entre las dos se queda el id mayor (en los feeds con
     * año, el del año nuevo, que es el que tiene viajes).
     */
    fun candidates(places: List<MotisPlace>): List<StopCandidate> {
        val kept = ArrayList<StopCandidate>()
        for (p in places) {
            val id = p.stopId?.takeIf { it.isNotBlank() } ?: continue
            val c = StopCandidate(id, p.parentId?.takeIf { it.isNotBlank() }, TransitMappers.clean(p.name), LatLng(p.lat, p.lon), p.modes.toSet())
            val dup = kept.indexOfFirst {
                localId(it.stopId) == localId(id) && norm(it.name) == norm(c.name) && distanceM(it.position, c.position) < DUP_MAX_M
            }
            when {
                dup < 0 -> kept.add(c)
                id > kept[dup].stopId -> kept[dup] = c.copy(modes = c.modes + kept[dup].modes)
                else -> kept[dup] = kept[dup].copy(modes = kept[dup].modes + c.modes)
            }
        }
        return kept
    }

    // ---- casado ----

    private const val NAME_WEIGHT_M = 40.0
    private const val TIE_M = 8.0
    private const val STOP_MAX_M = 35.0
    private const val STOP_MAX_NAMED_M = 80.0
    private const val STATION_MAX_M = 150.0
    private const val STATION_MAX_NAMED_M = 300.0
    private const val NAME_OK = 0.5
    private const val DUP_MAX_M = 50.0

    private data class Scored(val c: StopCandidate, val distM: Double, val sim: Double) {
        val score: Double get() = distM - NAME_WEIGHT_M * sim
    }

    fun match(query: TransitStopQuery, candidates: List<StopCandidate>): StopMatch {
        val kind = kind(query.category) ?: return fallback(query, Kind.PARADA)
        val modes = motisModes(query.category)
        val sameMode = candidates.filter { c -> c.modes.any { it in modes } }
        return when (kind) {
            Kind.PARADA -> matchStop(query, sameMode) ?: matchStop(query, candidates) ?: fallback(query, kind)
            Kind.ESTACION -> matchStation(query, sameMode) ?: fallback(query, kind)
        }
    }

    /**
     * Parada suelta: la mejor a ≤ 35 m (o ≤ 80 m si el nombre se parece). Si dos quedan a menos de 8 m de
     * puntuación (las dos aceras de la calle), gana la más cercana.
     */
    private fun matchStop(query: TransitStopQuery, list: List<StopCandidate>): StopMatch.ById? {
        val scored = list.map { Scored(it, distanceM(query.position, it.position), similarity(query.name, it.name)) }
            .filter { it.distM <= STOP_MAX_M || (it.distM <= STOP_MAX_NAMED_M && it.sim >= NAME_OK) }
        val best = scored.minByOrNull { it.score } ?: return null
        val chosen = scored.filter { it.score <= best.score + TIE_M }
            .minWith(compareBy<Scored> { it.distM }.thenByDescending { it.c.stopId })
        return StopMatch.ById(chosen.c.stopId, chosen.c.position, isStation = false)
    }

    /**
     * Estación: los andenes se agrupan por `parentId` (o por nombre igual) y se elige el grupo con mejor puntuación.
     * Se pregunta por el padre: MOTIS suma entonces todos sus andenes y los de igual nombre.
     */
    private fun matchStation(query: TransitStopQuery, list: List<StopCandidate>): StopMatch.ById? {
        val groups = list.groupBy { c -> c.parentId?.let { "p:" + localId(it) } ?: ("n:" + norm(c.name)) }
        val best = groups.values.mapNotNull { members ->
            val top = members.map { Scored(it, distanceM(query.position, it.position), similarity(query.name, it.name)) }
                .filter { it.distM <= STATION_MAX_M || (it.distM <= STATION_MAX_NAMED_M && it.sim >= NAME_OK) }
                .minByOrNull { it.score } ?: return@mapNotNull null
            val parent = members.mapNotNull { it.parentId }.maxOrNull()
            Triple(top, parent ?: top.c.stopId, members.size)
        }.minWithOrNull(
            compareBy<Triple<Scored, String, Int>> { it.first.score }.thenByDescending { it.third }.thenByDescending { it.second },
        ) ?: return null
        return StopMatch.ById(best.second, best.first.c.position, isStation = true)
    }

    // ---- nombre ----

    private val STOPWORDS = setOf("de", "del", "la", "el", "los", "las", "y", "do", "da", "dos", "das", "the", "of", "der", "die", "das", "am", "an")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")
    private val MARKS = Regex("\\p{M}+")

    /** Minúsculas, sin tildes ni puntuación: «Baixa / Chiado» → «baixa chiado». */
    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(NON_ALNUM, " ").trim()

    private fun tokens(s: String): Set<String> =
        norm(s).split(' ').filter { it.isNotEmpty() && it !in STOPWORDS && (it.length > 1 || it[0].isDigit()) }.toSet()

    /**
     * Parecido de 0 a 1: Jaccard sobre palabras (sin tildes ni puntuación) y +0,3 si un nombre contiene al otro
     * («Rennweg» dentro de «Wien Rennweg»). Sin nombre en el mapa → 0 (manda solo la posición).
     */
    fun similarity(a: String?, b: String): Double {
        if (a.isNullOrBlank()) return 0.0
        val ta = tokens(a)
        val tb = tokens(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val inter = ta.intersect(tb).size.toDouble()
        val jaccard = inter / (ta.union(tb).size)
        val contains = if (tb.containsAll(ta) || ta.containsAll(tb)) 0.3 else 0.0
        return (jaccard + contains).coerceAtMost(1.0)
    }

    fun distanceM(a: LatLng, b: LatLng): Double = TransitMappers.haversineM(a, b)
}
