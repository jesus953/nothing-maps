package com.nothingmaps.feature.place

import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitDeparture
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode

/**
 * Sección de transporte de la ficha de una parada o estación: las líneas que paran ahí y las próximas salidas
 * (como «Salidas» de la referencia). `null` en [PlaceSheetUiState.transit] = no se pinta (no es una parada, o la
 * zona no tiene datos).
 *
 * - [loading]: primera petición en curso, aún sin nada (la ficha pinta un esqueleto que reserva el hueco).
 * - [refreshing]: «Actualizar» en curso; lo ya cargado sigue a la vista.
 * - [error]: la última petición de salidas falló (sin red o servidor caído): «Sin conexión · Reintentar».
 * - [noDepartures]: el proveedor contestó sin salidas (pero sí hay líneas).
 * - [exhausted]: había salidas, pero ya han pasado todas las que se pidieron (la cuenta atrás corre sin red).
 */
data class StopTransitUi(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: Boolean = false,
    val lineGroups: List<LineGroupUi> = emptyList(),
    val departures: List<DepartureUi> = emptyList(),
    /** Salidas que esconde «Ver más» (0 = no hay botón). */
    val hiddenDepartures: Int = 0,
    val departuresExpanded: Boolean = false,
    val noDepartures: Boolean = false,
    val exhausted: Boolean = false,
)

/** Chapa de una línea: el nombre en texto sobre el color de la empresa (`NLineBadge`). */
data class LineBadgeUi(val name: String, val colorArgb: Int? = null, val textColorArgb: Int? = null)

/** Las líneas de un modo («Tranvía: O, 71»). [hidden] > 0 = chapa «+N» que despliega el resto. */
data class LineGroupUi(
    val mode: TransitMode,
    val modeLabel: String,
    val lines: List<LineBadgeUi>,
    val hidden: Int = 0,
)

/**
 * Una fila de «Próximas salidas». [departsIn] es «ahora», «en 3 min» o, a partir de una hora, la hora de reloj (y
 * entonces [clock] es `null` para no repetirla). [delay] «+3 min» solo con tiempo real y retraso. Cancelada: la
 * hora programada tachada y «Cancelado».
 */
data class DepartureUi(
    val line: LineBadgeUi,
    val headsign: String,
    val platform: String?,
    val departsIn: String,
    val clock: String?,
    val delay: String?,
    val late: Boolean,
    val cancelled: Boolean,
    /** Frase entera para TalkBack: «U6, hacia Siebenhirten, Andén 2, en 3 min, 14:26». */
    val description: String,
)

/**
 * De los modelos de transporte a los de la ficha. Puro (sin Android ni red): la cuenta atrás se recalcula con
 * [build] y otra hora [nowMs] sin volver a pedir nada.
 */
internal object StopTransitMapper {
    /** Salidas que se piden al proveedor y las que se ven antes de «Ver más». */
    const val REQUESTED_DEPARTURES = 12
    const val VISIBLE_DEPARTURES = 6

    /** Chapas por modo antes del «+N»; no se esconde una sola (un «+1» ocupa lo mismo que la chapa). */
    const val LINES_PER_GROUP = 8

    /** Una salida se quita de la lista un minuto después de su hora («ahora» mientras tanto). */
    private const val GONE_AFTER_MS = 60_000L

    private val MODE_ORDER = listOf(
        TransitMode.METRO, TransitMode.TREN, TransitMode.TRANVIA, TransitMode.BUS, TransitMode.AUTOCAR,
        TransitMode.FERRY, TransitMode.TELEFERICO, TransitMode.OTRO,
    )

    /**
     * La sección entera, o `null` si no hay nada que enseñar (zona sin datos: ni líneas ni salidas, sin error).
     * [lines]/[departures] `null` = aún no han llegado (o fallaron).
     */
    fun build(
        category: PoiCategory?,
        lines: List<TransitLine>?,
        departures: List<TransitDeparture>?,
        nowMs: Long,
        loading: Boolean,
        refreshing: Boolean,
        error: Boolean,
        linesExpanded: Boolean,
        departuresExpanded: Boolean,
    ): StopTransitUi? {
        if (loading) return StopTransitUi(loading = true)
        val groups = lineGroups(lines.orEmpty(), category, linesExpanded)
        val upcoming = upcoming(departures.orEmpty(), nowMs)
        if (!error && groups.isEmpty() && departures.isNullOrEmpty()) return null
        val visible = if (departuresExpanded) upcoming else upcoming.take(VISIBLE_DEPARTURES)
        return StopTransitUi(
            refreshing = refreshing,
            error = error,
            lineGroups = groups,
            departures = visible.map { departure(it, nowMs) },
            hiddenDepartures = (upcoming.size - VISIBLE_DEPARTURES).coerceAtLeast(0),
            departuresExpanded = departuresExpanded,
            noDepartures = !error && departures != null && departures.isEmpty(),
            exhausted = !error && !departures.isNullOrEmpty() && upcoming.isEmpty(),
        )
    }

    /**
     * Agrupadas por modo: primero el de la propia parada (en una parada de tranvía, los tranvías), luego metro, tren,
     * tranvía, bus… Dentro de cada grupo, el orden del repositorio (ya ordenadas) sin repetidas.
     */
    fun lineGroups(lines: List<TransitLine>, category: PoiCategory?, expanded: Boolean): List<LineGroupUi> {
        val preferred = category?.let(::modeOf)
        val order = listOfNotNull(preferred) + MODE_ORDER.filter { it != preferred }
        val byMode = lines.distinctBy { it.mode to it.name.trim() }.groupBy { it.mode }
        return order.mapNotNull { mode ->
            val group = byMode[mode].orEmpty().filter { it.name.isNotBlank() }
            if (group.isEmpty()) return@mapNotNull null
            val collapse = !expanded && group.size > LINES_PER_GROUP + 1
            val shown = if (collapse) group.take(LINES_PER_GROUP) else group
            LineGroupUi(
                mode = mode,
                modeLabel = TransitText.modeName(mode),
                lines = shown.map(::badge),
                hidden = group.size - shown.size,
            )
        }
    }

    /** Las que aún no han pasado, por hora real (la programada si va cancelada). */
    fun upcoming(departures: List<TransitDeparture>, nowMs: Long): List<TransitDeparture> =
        departures.filter { it.time.epochMs >= nowMs - GONE_AFTER_MS }.sortedBy { it.time.epochMs }

    fun departure(d: TransitDeparture, nowMs: Long): DepartureUi {
        val zone = d.zoneId
        val headsign = d.headsign?.takeIf { it.isNotBlank() } ?: d.line.longName?.takeIf { it.isNotBlank() }
            ?: TransitText.modeName(d.line.mode)
        val platform = d.track?.takeIf { it.isNotBlank() }?.let(TransitText::platform)
        val cancelled = d.cancelled
        // Cancelada: ni cuenta atrás ni retraso, solo la hora que tenía (tachada en pantalla).
        val clock = TransitText.clock(if (cancelled) d.time.scheduledEpochMs else d.time.epochMs, zone)
        val departsIn = if (cancelled) TransitText.cancelled() else TransitText.departsIn(nowMs, d.time.epochMs, zone)
        val delay = if (cancelled) null else TransitText.delay(d.time)
        val delayMin = d.time.delayMin
        val description = buildList {
            add(d.line.name)
            add(TransitText.toward(headsign))
            platform?.let(::add)
            if (cancelled) {
                add(TransitText.cancelled())
                add(clock)
            } else {
                add(departsIn)
                if (departsIn != clock) add(clock)
                if (delay != null) add(delayPhrase(delayMin))
            }
        }.joinToString(", ")
        return DepartureUi(
            line = badge(d.line),
            headsign = headsign,
            platform = platform,
            departsIn = departsIn,
            clock = if (cancelled || departsIn != clock) clock else null,
            delay = delay,
            late = delayMin > 0,
            cancelled = cancelled,
            description = description,
        )
    }

    private fun delayPhrase(min: Int): String = if (min > 0) {
        tr("con $min min de retraso", "$min min late", "com $min min de atraso")
    } else {
        val m = -min
        tr("adelantado $m min", "$m min early", "adiantado $m min")
    }

    private fun badge(line: TransitLine) = LineBadgeUi(line.name.trim(), line.colorArgb, line.textColorArgb)

    /** Modo de las líneas de una parada según su categoría del mapa. */
    fun modeOf(category: PoiCategory): TransitMode? = when (category) {
        PoiCategory.METRO -> TransitMode.METRO
        PoiCategory.TREN -> TransitMode.TREN
        PoiCategory.TRANVIA -> TransitMode.TRANVIA
        PoiCategory.BUS -> TransitMode.BUS
        PoiCategory.FERRY -> TransitMode.FERRY
        PoiCategory.TELEFERICO -> TransitMode.TELEFERICO
        else -> null
    }
}
