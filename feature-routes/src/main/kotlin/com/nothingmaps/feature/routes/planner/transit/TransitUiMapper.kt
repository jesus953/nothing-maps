package com.nothingmaps.feature.routes.planner.transit

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RideLeg
import com.nothingmaps.core.model.TransitItinerary
import com.nothingmaps.core.model.TransitLeg
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitStop
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.WalkLeg
import com.nothingmaps.core.ui.model.TransitChainItemUi
import com.nothingmaps.core.ui.model.TransitDetailUi
import com.nothingmaps.core.ui.model.TransitIntermediateStopUi
import com.nothingmaps.core.ui.model.TransitLineUi
import com.nothingmaps.core.ui.model.TransitOptionUi
import com.nothingmaps.core.ui.model.TransitRailUi
import com.nothingmaps.core.ui.model.TransitTimelineRowUi

/**
 * De [TransitItinerary] (modelo propio, sin nada del proveedor) a los `…Ui` de la pestaña de transporte y a las
 * rutas del mapa. Pura (sin Context): los textos salen de [TransitText] y de [tr], así que dice lo mismo que la
 * ficha de la parada. Cada hora se pinta en la zona de SU parada (un Viena–Lisboa no se pinta con la hora del móvil).
 */
internal class TransitUiMapper(private val format: FormatUseCase = FormatUseCase()) {

    /** Clave estable de una opción: misma salida, llegada y vehículos = misma opción (para no duplicar al pedir más). */
    fun id(itinerary: TransitItinerary): String = buildString {
        append(itinerary.startMs).append('-').append(itinerary.endMs)
        itinerary.rides.forEach { append('|').append(it.line.name).append('@').append(it.from.name).append('@').append(it.startMs) }
    }

    /** La que se dibuja en el mapa con la lista y da el tiempo de la pestaña: la más rápida que no esté cancelada. */
    fun best(itineraries: List<TransitItinerary>): TransitItinerary? =
        itineraries.filterNot { cancelled(it) }.minWithOrNull(compareBy<TransitItinerary> { it.durationMin }.thenBy { it.startMs })

    /** Tiempo de la pestaña «Transporte» («25 min», «1 h 12 min»). */
    fun tabLabel(itinerary: TransitItinerary): String = format.duration(itinerary.durationMin * 60.0)

    fun option(itinerary: TransitItinerary): TransitOptionUi {
        val zones = Zones(itinerary)
        val firstRide = itinerary.rides.firstOrNull()
        val departureMs = firstRide?.let { departureMs(it) } ?: itinerary.startMs
        val departureZone = firstRide?.from?.let { zones.of(it) } ?: zones.start
        val minutes = itinerary.durationMin.coerceAtLeast(1)
        return TransitOptionUi(
            id = id(itinerary),
            duration = durationParts(minutes),
            durationLabel = format.duration(minutes * 60.0),
            timeRange = "${TransitText.clock(itinerary.startMs, zones.start)} – ${TransitText.clock(itinerary.endMs, zones.end)}",
            chain = chain(itinerary),
            departure = firstRide?.let { ride ->
                val clock = TransitText.clock(departureMs, departureZone)
                val stop = ride.from.name
                tr(
                    es = "Sale a las $clock de $stop",
                    en = "Leaves at $clock from $stop",
                    pt = "Sai às $clock de $stop",
                    ptPt = "Parte às $clock de $stop",
                )
            },
            departureEpochMs = departureMs,
            departureZoneId = departureZone,
            transfers = TransitText.transfers(itinerary.transfers),
            walk = itinerary.walkM.takeIf { it >= MIN_WALK_TO_SHOW_M }?.let { m ->
                val d = format.distance(m)
                tr(es = "$d a pie", en = "$d walk", pt = "$d a pé")
            },
            delay = firstRide?.from?.departure?.let { TransitText.delay(it) },
            cancelled = cancelled(itinerary),
            hasAlerts = itinerary.rides.any { it.alerts.isNotEmpty() },
        )
    }

    /**
     * Cadena «a pie 3 › U6 › a pie 4»: los vehículos siempre; a pie, el primer y el último tramo si es de al menos un
     * minuto y los transbordos a pie de 2 min o más (los de dentro de la misma estación solo meten ruido).
     */
    fun chain(itinerary: TransitItinerary): List<TransitChainItemUi> {
        val legs = itinerary.legs
        if (legs.none { it is RideLeg }) {
            return listOf(TransitChainItemUi.Walk(itinerary.durationMin.coerceAtLeast(1).toString()))
        }
        return legs.mapIndexedNotNull { i, leg ->
            when (leg) {
                is RideLeg -> TransitChainItemUi.Ride(lineUi(leg.line))
                is WalkLeg -> {
                    val edge = i == 0 || i == legs.lastIndex
                    val min = leg.durationMin
                    if ((edge && min >= 1) || (!edge && min >= TRANSFER_WALK_MIN)) TransitChainItemUi.Walk(min.toString()) else null
                }
            }
        }
    }

    fun detail(itinerary: TransitItinerary, originName: String, destinationName: String): TransitDetailUi {
        val zones = Zones(itinerary)
        val legs = itinerary.legs
        // Un tramo a pie de nada al principio o al final (el origen ya es la parada) no se enseña.
        val shown = legs.filterIndexed { i, leg ->
            !(leg is WalkLeg && (i == 0 || i == legs.lastIndex) && legs.size > 1 && negligible(leg))
        }
        val rows = mutableListOf<TransitTimelineRowUi>()
        rows += TransitTimelineRowUi.Endpoint(
            time = TransitText.clock(itinerary.startMs, zones.start),
            name = originName,
            destination = false,
            above = null,
            below = TransitRailUi.WALK,
        )
        shown.forEachIndexed { i, leg ->
            val prev = shown.getOrNull(i - 1)
            val next = shown.getOrNull(i + 1)
            when (leg) {
                is WalkLeg -> {
                    val betweenRides = prev is RideLeg && next is RideLeg
                    rows += if (betweenRides && negligible(leg)) {
                        TransitTimelineRowUi.Transfer(transferText(waitMin = waitMin(leg.startMs, next)), TransitRailUi.WALK, TransitRailUi.WALK)
                    } else {
                        val walk = walkText(leg)
                        TransitTimelineRowUi.Walk(if (betweenRides) "${transferWord()} · $walk" else walk)
                    }
                }
                is RideLeg -> {
                    if (prev is RideLeg) {
                        // Dos vehículos seguidos sin tramo a pie: transbordo en la misma parada.
                        rows += TransitTimelineRowUi.Transfer(transferText(waitMin(prev.endMs, leg)), TransitRailUi.WALK, TransitRailUi.WALK)
                    }
                    rows += rideRows(leg, zones)
                }
            }
        }
        rows += TransitTimelineRowUi.Endpoint(
            time = TransitText.clock(itinerary.endMs, zones.end),
            name = destinationName,
            destination = true,
            above = TransitRailUi.WALK,
            below = null,
        )
        return TransitDetailUi(option = option(itinerary), rows = rows)
    }

    private fun rideRows(ride: RideLeg, zones: Zones): List<TransitTimelineRowUi> {
        val color = lineColor(ride.line)
        val rail = TransitRailUi(color)
        val departure = ride.from.departure
        val arrival = ride.to.arrival
        val minutes = ride.durationMin
        return listOf(
            TransitTimelineRowUi.Stop(
                time = TransitText.clock(departureMs(ride), zones.of(ride.from)),
                name = ride.from.name,
                colorArgb = color,
                above = TransitRailUi.WALK,
                below = rail,
                line = lineUi(ride.line),
                toward = ride.headsign?.takeIf { it.isNotBlank() }?.let { TransitText.toward(it) },
                platform = ride.from.track?.takeIf { it.isNotBlank() }?.let { TransitText.platform(it) },
                delay = departure?.let { TransitText.delay(it) },
                cancelled = ride.cancelled,
            ),
            TransitTimelineRowUi.Ride(
                colorArgb = color,
                stopsLabel = "${TransitText.stops(ride.intermediateStops.size + 1)} · ${format.duration(minutes.coerceAtLeast(1) * 60.0)}",
                intermediate = ride.intermediateStops.map { stop ->
                    val t = stop.departure ?: stop.arrival
                    TransitIntermediateStopUi(time = t?.let { TransitText.clock(it.epochMs, zones.of(stop)) }, name = stop.name)
                },
                alerts = ride.alerts.filter { it.isNotBlank() },
                above = rail,
                below = rail,
            ),
            TransitTimelineRowUi.Stop(
                time = TransitText.clock(arrival?.epochMs ?: ride.endMs, zones.of(ride.to)),
                name = ride.to.name,
                colorArgb = color,
                above = rail,
                below = TransitRailUi.WALK,
                platform = ride.to.track?.takeIf { it.isNotBlank() }?.let { TransitText.platform(it) },
                delay = arrival?.let { TransitText.delay(it) },
                cancelled = ride.cancelled,
            ),
        )
    }

    /**
     * La opción en el mapa: cada tramo en vehículo continuo con el color de su línea (gris claro si no trae) y
     * puntos en la subida y la bajada; los tramos a pie, con el punteado de las rutas a pie.
     */
    fun mapRoutes(itinerary: TransitItinerary): List<RouteDisplay> {
        val key = id(itinerary).hashCode().toUInt().toString(16)
        return itinerary.legs.mapIndexedNotNull { i, leg ->
            val geometry = geometryOf(leg)
            if (geometry.size < 2) return@mapIndexedNotNull null
            when (leg) {
                is RideLeg -> RouteDisplay(
                    id = "transit-$key-$i",
                    mode = TravelMode.COCHE,
                    geometry = geometry,
                    role = RouteRole.PRINCIPAL,
                    lineColorArgb = lineColor(leg.line) ?: NO_COLOR_ARGB,
                )
                is WalkLeg -> RouteDisplay(id = "transit-$key-$i", mode = TravelMode.PIE, geometry = geometry, role = RouteRole.PRINCIPAL)
            }
        }
    }

    private fun geometryOf(leg: TransitLeg): List<LatLng> {
        if (leg.geometry.size >= 2) return leg.geometry
        // Sin trazado: por las paradas (en vehículo) o en línea recta (a pie), mejor que no pintar nada.
        val points = when (leg) {
            is RideLeg -> listOf(leg.from.position) + leg.intermediateStops.map { it.position } + leg.to.position
            is WalkLeg -> listOf(leg.from.position, leg.to.position)
        }
        return points.zipWithNext().filter { (a, b) -> a != b }.let { if (it.isEmpty()) emptyList() else points }
    }

    private fun walkText(leg: WalkLeg): String {
        val walk = tr("A pie", "Walk", "A pé")
        val duration = format.duration(leg.durationMin.coerceAtLeast(1) * 60.0)
        // Sin trazado (los transbordos), la distancia del proveedor es en línea recta: solo los minutos.
        return if (leg.distanceM >= 1.0 && leg.geometry.size >= 2) "$walk · $duration · ${format.distance(leg.distanceM)}" else "$walk · $duration"
    }

    private fun transferWord(): String = tr("Transbordo", "Change", "Baldeação", ptPt = "Transbordo")

    private fun transferText(waitMin: Int): String = if (waitMin >= 1) {
        "${transferWord()} · " + tr("espera $waitMin min", "wait $waitMin min", "espera $waitMin min")
    } else {
        transferWord()
    }

    private fun waitMin(fromMs: Long, next: TransitLeg?): Int {
        val to = (next as? RideLeg)?.let { departureMs(it) } ?: next?.startMs ?: return 0
        return Math.floorDiv(to - fromMs + 30_000L, 60_000L).toInt().coerceAtLeast(0)
    }

    private fun negligible(leg: WalkLeg): Boolean = leg.durationMin < 1 && leg.distanceM < NEGLIGIBLE_WALK_M

    private fun departureMs(ride: RideLeg): Long = ride.from.departure?.epochMs ?: ride.startMs

    private fun cancelled(itinerary: TransitItinerary): Boolean = itinerary.rides.any { it.cancelled }

    private fun lineColor(line: TransitLine): Int? = line.colorArgb?.let { it or OPAQUE }

    private fun lineUi(line: TransitLine) = TransitLineUi(
        name = line.name,
        mode = line.mode,
        colorArgb = line.colorArgb,
        textColorArgb = line.textColorArgb,
    )

    private fun durationParts(minutes: Int): List<Pair<String, String>> {
        if (minutes < 60) return listOf(minutes.toString() to MIN)
        val h = minutes / 60
        val m = minutes % 60
        return if (m == 0) listOf(h.toString() to "h") else listOf(h.toString() to "h", m.toString() to MIN)
    }

    /** Zona de cada parada; si una no la trae (el origen y el destino a pie no la traen), la del viaje. */
    private class Zones(itinerary: TransitItinerary) {
        private val stops: List<TransitStop> = itinerary.legs.flatMap { listOf(it.from, it.to) }
        private val fallbackStart = stops.firstNotNullOfOrNull { it.zoneId }
        private val fallbackEnd = stops.asReversed().firstNotNullOfOrNull { it.zoneId }
        val start: String? = itinerary.legs.first().from.zoneId ?: fallbackStart
        val end: String? = itinerary.legs.last().to.zoneId ?: fallbackEnd
        fun of(stop: TransitStop): String? = stop.zoneId ?: fallbackStart
    }

    companion object {
        private const val MIN = "min"
        private const val TRANSFER_WALK_MIN = 2
        private const val MIN_WALK_TO_SHOW_M = 50.0
        private const val NEGLIGIBLE_WALK_M = 30.0
        private const val OPAQUE = 0xFF000000.toInt()

        /** Gris claro (`g79`) para las líneas que no publican color. */
        const val NO_COLOR_ARGB = 0xFFC9C9C9.toInt()
    }
}
