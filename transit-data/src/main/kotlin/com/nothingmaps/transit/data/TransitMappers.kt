package com.nothingmaps.transit.data

import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RideLeg
import com.nothingmaps.core.model.TransitDeparture
import com.nothingmaps.core.model.TransitItinerary
import com.nothingmaps.core.model.TransitLeg
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitPlan
import com.nothingmaps.core.model.TransitStop
import com.nothingmaps.core.model.TransitTime
import com.nothingmaps.core.model.WalkLeg
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Conversión de MOTIS a los modelos propios de `core-model` (`Transit.kt`). Todo puro y sin red: se prueba con
 * las respuestas grabadas. Quien pinta no ve nada de MOTIS.
 */
internal object TransitMappers {

    // ---- modos ----

    /** Modos de calle o bajo demanda: no son una línea que se pueda enseñar con su chapa. */
    private val NON_LINE_MODES = setOf(
        "WALK", "BIKE", "RENTAL", "CAR", "HGV", "CAR_PARKING", "CAR_DROPOFF",
        "ODM", "RIDE_SHARING", "FLEX", "DEBUG_BUS_ROUTE", "DEBUG_RAILWAY_ROUTE", "DEBUG_FERRY_ROUTE",
    )

    /** Modo MOTIS → modo propio; null = no es transporte de línea (a pie, bici, coche, bajo demanda…). */
    fun mode(motis: String): TransitMode? = when (motis.uppercase()) {
        "SUBWAY", "METRO" -> TransitMode.METRO
        "RAIL", "HIGHSPEED_RAIL", "LONG_DISTANCE", "NIGHT_RAIL", "REGIONAL_RAIL", "REGIONAL_FAST_RAIL", "SUBURBAN" ->
            TransitMode.TREN
        "TRAM" -> TransitMode.TRANVIA
        "BUS" -> TransitMode.BUS
        "COACH" -> TransitMode.AUTOCAR
        "FERRY" -> TransitMode.FERRY
        "AERIAL_LIFT", "AREAL_LIFT", "FUNICULAR", "CABLE_CAR" -> TransitMode.TELEFERICO
        in NON_LINE_MODES -> null
        else -> TransitMode.OTRO   // AIRPLANE, OTHER y cualquier modo de transporte nuevo
    }

    /** Lo que se pide a `plan` en `transitModes`: todo lo de línea, sin avión ni transporte a demanda. */
    const val PLAN_TRANSIT_MODES = "TRAM,SUBWAY,FERRY,BUS,COACH,RAIL,FUNICULAR,AERIAL_LIFT,OTHER"

    // ---- nombre y colores de la línea ----

    private const val MAX_LONG_NAME_AS_SHORT = 18
    private val SPACES = Regex("\\s+")
    private val AGENCY_SEPARATOR = Regex("^\\s*[-–—:·|]\\s*")

    /**
     * Nombre de la chapa: `displayName` o `routeShortName`, sin el prefijo de la empresa cuando lo trae
     * («ALSA - L7» → «L7»). Si queda vacío, el nombre largo recortado; después el número de tren; y por último el
     * nombre del modo («Autobús»), para no pintar nunca una chapa en blanco.
     */
    fun lineName(
        displayName: String?,
        shortName: String?,
        longName: String?,
        tripShortName: String?,
        agency: String?,
        mode: TransitMode,
    ): String {
        val raw = clean(displayName).ifEmpty { clean(shortName) }
        val stripped = stripAgency(raw, clean(agency))
        if (stripped.isNotEmpty()) return stripped
        val long = clean(longName)
        if (long.isNotEmpty()) return shorten(long)
        val trip = clean(tripShortName)
        if (trip.isNotEmpty()) return trip
        return TransitText.modeName(mode)
    }

    /** «ALSA - L7» → «L7» solo si detrás del nombre de la empresa hay un separador («ALSA L7» se deja igual). */
    fun stripAgency(name: String, agency: String): String {
        if (agency.isEmpty() || !name.startsWith(agency, ignoreCase = true)) return name
        val rest = name.substring(agency.length)
        val sep = AGENCY_SEPARATOR.find(rest) ?: return name
        return rest.substring(sep.range.last + 1).trim()
    }

    private fun shorten(s: String): String {
        if (s.length <= MAX_LONG_NAME_AS_SHORT) return s
        val cut = s.substring(0, MAX_LONG_NAME_AS_SHORT)
        val atWord = cut.substringBeforeLast(' ', cut).trimEnd(' ', '-', '/', ',', '.')
        return (if (atWord.length >= MAX_LONG_NAME_AS_SHORT / 2) atWord else cut.trimEnd()) + "…"
    }

    /** Recorta y junta espacios repetidos (MOTIS trae nombres largos con relleno: «C3      »). */
    fun clean(s: String?): String = s?.trim()?.replace(SPACES, " ").orEmpty()

    /** «9d6830» / «#9D6830» → ARGB opaco; null si no hay o no es un color de 6 cifras hexadecimales. */
    fun color(hex: String?): Int? {
        val h = hex?.trim()?.removePrefix("#") ?: return null
        if (h.length != 6 || !h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return (0xFF000000L or h.toLong(16)).toInt()
    }

    fun line(
        displayName: String?,
        shortName: String?,
        longName: String?,
        tripShortName: String?,
        agency: String?,
        mode: TransitMode,
        routeColor: String?,
        routeTextColor: String?,
    ): TransitLine {
        val bg = color(routeColor)
        return TransitLine(
            name = lineName(displayName, shortName, longName, tripShortName, agency, mode),
            mode = mode,
            colorArgb = bg,
            // El color de texto sin su fondo no sirve (texto negro sobre la chapa gris): solo si hay fondo.
            textColorArgb = if (bg != null) color(routeTextColor) else null,
            agency = clean(agency).ifEmpty { null },
            longName = clean(longName).ifEmpty { null },
        )
    }

    // ---- horas ----

    private val REAL_TIME_REASONS = setOf("OBSERVED", "PROPAGATED", "PREDICTED")

    /** ISO-8601 («2026-12-27T13:34:00Z», también con desfase «+01:00») → epoch ms; null si no se entiende. */
    fun epochMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
    }

    /** Hora de paso; [reason] (`…TimestampReason`) dice si es tiempo real. Sin hora → null. */
    fun time(real: String?, scheduled: String?, reason: String?, fallbackRealTime: Boolean = false): TransitTime? {
        val r = epochMs(real)
        val s = epochMs(scheduled)
        val epoch = r ?: s ?: return null
        val rt = if (reason != null) reason in REAL_TIME_REASONS else fallbackRealTime
        return TransitTime(epochMs = epoch, scheduledEpochMs = s ?: epoch, realTime = rt && r != null)
    }

    // ---- paradas y trazado ----

    fun track(p: MotisPlace): String? = clean(p.track).ifEmpty { clean(p.scheduledTrack) }.ifEmpty { null }

    fun stop(p: MotisPlace, nameOverride: String? = null): TransitStop = TransitStop(
        name = nameOverride ?: clean(p.name),
        position = LatLng(p.lat, p.lon),
        track = track(p),
        arrival = time(p.arrival, p.scheduledArrival, p.arrivalTimestampReason),
        departure = time(p.departure, p.scheduledDeparture, p.departureTimestampReason),
        zoneId = p.tz?.takeIf { it.isNotBlank() },
    )

    /** Polyline de Google con la precisión que diga MOTIS (6 en v2+; 7 en v1). Cadena rota → lo leído hasta ahí. */
    fun decodePolyline(encoded: String, precision: Int): List<LatLng> {
        if (encoded.isEmpty()) return emptyList()
        val factor = Math.pow(10.0, precision.coerceIn(1, 9).toDouble())
        val points = ArrayList<LatLng>()
        var index = 0
        var lat = 0L
        var lon = 0L
        while (index < encoded.length) {
            val dLat = readValue(encoded, index) ?: break
            index = dLat.second
            val dLon = readValue(encoded, index) ?: break
            index = dLon.second
            lat += dLat.first
            lon += dLon.first
            points.add(LatLng(lat / factor, lon / factor))
        }
        return points
    }

    private fun readValue(s: String, start: Int): Pair<Long, Int>? {
        var index = start
        var result = 0L
        var shift = 0
        while (true) {
            if (index >= s.length) return null
            val b = s[index].code - 63
            index++
            result = result or ((b and 0x1f).toLong() shl shift)
            shift += 5
            if (b < 0x20) break
        }
        val delta = if (result and 1L != 0L) (result shr 1).inv() else result shr 1
        return delta to index
    }

    fun geometry(p: MotisEncodedPolyline?): List<LatLng> = p?.let { decodePolyline(it.points, it.precision) }.orEmpty()

    fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - min(1.0, h)))
    }

    private fun lengthM(points: List<LatLng>): Double = points.zipWithNext().sumOf { (a, b) -> haversineM(a, b) }

    private const val EARTH_RADIUS_M = 6_371_000.0

    // ---- avisos ----

    private const val MAX_ALERT_CHARS = 300

    /** «Cabecera: descripción» (o la que haya), sin repetidos. MOTIS ya elige el idioma con `language`. */
    fun alerts(list: List<MotisAlert>?): List<String> = list.orEmpty().mapNotNull { a ->
        val header = clean(a.headerText)
        val description = a.descriptionText.trim()
        val text = when {
            header.isEmpty() -> description
            description.isEmpty() -> header
            description.startsWith(header, ignoreCase = true) -> description
            else -> "$header: $description"
        }
        text.takeIf { it.isNotEmpty() }?.let { if (it.length > MAX_ALERT_CHARS) it.take(MAX_ALERT_CHARS - 1).trimEnd() + "…" else it }
    }.distinct()

    // ---- plan ----

    fun originName(): String = tr("Origen", "Origin", "Origem")
    fun destinationName(): String = tr("Destino", "Destination", "Destino")

    /**
     * Respuesta de `plan` → [TransitPlan]. Se descartan las rutas con tramos que no son a pie ni de línea (bici,
     * coche, a demanda: no se piden, y si llegan no se pueden enseñar con honradez como «a pie»). Si no hay
     * ninguna ruta de transporte pero sí una a pie (MOTIS quita las de transporte más lentas que ir andando), se
     * devuelve esa: un [TransitItinerary] con un único [WalkLeg] (`rides` vacío).
     */
    fun plan(r: MotisPlanResponse): TransitPlan {
        val transit = r.itineraries.mapNotNull(::itinerary).filter { it.rides.isNotEmpty() }
        val list = transit.ifEmpty {
            r.direct.filter { it.legs.isNotEmpty() && it.legs.all { l -> l.mode == "WALK" } }.mapNotNull(::itinerary).take(1)
        }
        return TransitPlan(
            itineraries = list,
            laterCursor = r.nextPageCursor?.takeIf { it.isNotBlank() },
            earlierCursor = r.previousPageCursor?.takeIf { it.isNotBlank() },
        )
    }

    fun itinerary(it: MotisItinerary): TransitItinerary? {
        if (it.legs.isEmpty()) return null
        val last = it.legs.lastIndex
        val legs = it.legs.mapIndexed { i, leg ->
            val fromName = if (i == 0 && leg.from.stopId == null) originName() else null
            val toName = if (i == last && leg.to.stopId == null) destinationName() else null
            leg(leg, fromName, toName) ?: return null
        }
        return TransitItinerary(legs)
    }

    fun leg(l: MotisLeg, fromName: String? = null, toName: String? = null): TransitLeg? {
        val start = epochMs(l.startTime) ?: return null
        val end = epochMs(l.endTime) ?: return null
        val from = stop(l.from, fromName)
        val to = stop(l.to, toName)
        val geometry = geometry(l.legGeometry)
        if (l.mode == "WALK") {
            // Con detailedTransfers=false los transbordos llegan sin trazado ni distancia: se estima en línea recta.
            val distance = l.distance
                ?: if (geometry.size >= 2) lengthM(geometry) else haversineM(from.position, to.position)
            return WalkLeg(from = from, to = to, startMs = start, endMs = end, geometry = geometry, distanceM = distance)
        }
        val mode = mode(l.mode) ?: return null
        return RideLeg(
            line = line(l.displayName, l.routeShortName, l.routeLongName, l.tripShortName, l.agencyName, mode, l.routeColor, l.routeTextColor),
            headsign = clean(l.headsign).ifEmpty { null },
            from = from.copy(departure = from.departure ?: time(l.startTime, l.scheduledStartTime, null, l.realTime)),
            to = to.copy(arrival = to.arrival ?: time(l.endTime, l.scheduledEndTime, null, l.realTime)),
            intermediateStops = l.intermediateStops.orEmpty().map { stop(it) },
            startMs = start,
            endMs = end,
            geometry = geometry,
            realTime = l.realTime,
            cancelled = l.cancelled == true || l.from.cancelled == true,
            alerts = alerts(l.alerts),
        )
    }

    // ---- salidas ----

    /**
     * `stoptimes` → salidas: solo donde se puede subir (no llegadas finales), sin duplicados (el mismo viaje llega
     * por dos feeds, p. ej. «…Flex-2026» y «…Flex-2027»), ordenadas por hora (la real si hay tiempo real).
     */
    fun departures(r: MotisStopTimesResponse): List<TransitDeparture> {
        val byKey = LinkedHashMap<String, TransitDeparture>()
        for (st in r.stopTimes) {
            if (st.pickupDropoffType == "NOT_ALLOWED") continue
            val p = st.place
            val time = time(p.departure, p.scheduledDeparture, p.departureTimestampReason, st.realTime) ?: continue
            val mode = mode(st.mode) ?: continue
            val line = line(st.displayName, st.routeShortName, st.routeLongName, st.tripShortName, st.agencyName, mode, st.routeColor, st.routeTextColor)
            val departure = TransitDeparture(
                line = line,
                headsign = clean(st.headsign).ifEmpty { null },
                time = time,
                track = track(p),
                stopName = clean(p.name).ifEmpty { null },
                zoneId = p.tz?.takeIf { it.isNotBlank() },
                cancelled = st.cancelled || st.tripCancelled || p.cancelled == true,
            )
            // Mismo modo + misma línea + mismo destino + misma hora programada = el mismo viaje visto por otro feed
            // (el destino hace falta: la U6 puede salir en el mismo minuto hacia los dos lados).
            val key = "${mode.name}|${normKey(line.name)}|${normKey(st.headsign)}|${Math.floorDiv(time.scheduledEpochMs, 60_000L)}"
            val prev = byKey[key]
            // Entre duplicados gana el que trae tiempo real, y si no, el que trae color.
            val better = prev == null ||
                (!prev.time.realTime && departure.time.realTime) ||
                (prev.time.realTime == departure.time.realTime && prev.line.colorArgb == null && line.colorArgb != null)
            if (better) byKey[key] = departure
        }
        return byKey.values.sortedWith(
            compareBy<TransitDeparture> { it.time.epochMs }.thenComparator { a, b -> naturalCompare(a.line.name, b.line.name) },
        )
    }

    // ---- líneas de una parada ----

    private val TRAIN_NUMBER = Regex("^([A-Za-zÀ-ÿ]{1,5})\\s+\\d{2,6}$")
    private val CATEGORY_PREFIX = Regex("^([A-Z][A-Za-z]{0,3})\\s")

    /**
     * Algunas empresas de tren publican una «ruta» por cada tren (ÖBB: «REX 1642», «REX 2522»… cientos en una
     * estación). Para la lista de líneas se agrupan por su categoría («REX», «RJX»); las salidas y las rutas
     * conservan el número del tren. Sin nombre corto, MÁV da solo el largo («EC HORTOBÁGY», «EC AVALA/BARTÓK…»):
     * basta la categoría. [fromLongName] = el nombre de la chapa salió del nombre largo.
     */
    fun lineGroupName(line: TransitLine, fromLongName: Boolean = false): String {
        if (line.mode != TransitMode.TREN) return line.name
        TRAIN_NUMBER.matchEntire(line.name)?.let { return it.groupValues[1] }
        if (fromLongName) CATEGORY_PREFIX.find(line.longName ?: line.name)?.let { return it.groupValues[1] }
        return line.name
    }

    /**
     * `stop` → líneas: una por línea (MOTIS da una ruta por sentido y por feed), sin las de transporte a demanda,
     * ordenadas por modo (los de [preferredModes] primero, luego el orden de [TransitMode]) y en orden natural.
     */
    fun lines(r: MotisStopResponse, preferredModes: List<TransitMode> = emptyList()): List<TransitLine> {
        val byKey = LinkedHashMap<String, TransitLine>()
        for (route in r.routes) {
            val mode = mode(route.mode) ?: continue
            val raw = line(null, route.routeShortName, route.routeLongName, null, route.agencyName, mode, route.routeColor, route.routeTextColor)
            val groupName = lineGroupName(raw, fromLongName = clean(route.routeShortName).isEmpty())
            val l = if (groupName != raw.name) raw.copy(name = groupName, longName = null) else raw
            val key = "${mode.name}|${normKey(l.name)}"
            val prev = byKey[key]
            // Entre duplicados se queda el que trae color (otro feed puede no darlo).
            if (prev == null || (prev.colorArgb == null && l.colorArgb != null)) byKey[key] = l
        }
        return sortLines(byKey.values.toList(), preferredModes)
    }

    fun sortLines(lines: List<TransitLine>, preferredModes: List<TransitMode> = emptyList()): List<TransitLine> {
        fun rank(m: TransitMode): Int = preferredModes.indexOf(m).let { if (it >= 0) it else preferredModes.size + m.ordinal }
        return lines.sortedWith { a, b ->
            val byMode = rank(a.mode).compareTo(rank(b.mode))
            if (byMode != 0) byMode else naturalCompare(a.name, b.name)
        }
    }

    private fun normKey(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /** Orden natural: «2» < «12», «U2» < «U12», «N6» < «N71»; los números van antes que las letras. */
    fun naturalCompare(a: String, b: String): Int {
        val ca = chunks(a)
        val cb = chunks(b)
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val xNum = x[0].isDigit()
            val yNum = y[0].isDigit()
            val c = when {
                xNum && yNum -> x.trimStart('0').length.compareTo(y.trimStart('0').length).takeIf { it != 0 }
                    ?: x.trimStart('0').compareTo(y.trimStart('0'))
                xNum -> -1
                yNum -> 1
                else -> x.compareTo(y, ignoreCase = true)
            }
            if (c != 0) return c
        }
        return ca.size.compareTo(cb.size).takeIf { it != 0 } ?: a.compareTo(b)
    }

    private fun chunks(s: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in s) {
            if (!ch.isLetterOrDigit()) {
                if (sb.isNotEmpty()) { out.add(sb.toString()); sb.clear() }
                continue
            }
            if (sb.isNotEmpty() && sb.last().isDigit() != ch.isDigit()) { out.add(sb.toString()); sb.clear() }
            sb.append(ch)
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        return out
    }
}
