package com.nothingmaps.feature.routes.planner.transit

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RideLeg
import com.nothingmaps.core.model.TransitDeparture
import com.nothingmaps.core.model.TransitItinerary
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitPlan
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitRepository
import com.nothingmaps.core.model.TransitStop
import com.nothingmaps.core.model.TransitStopQuery
import com.nothingmaps.core.model.TransitTime
import com.nothingmaps.core.model.WalkLeg
import java.time.Instant

/**
 * Viajes de prueba con los nombres, líneas y colores de las respuestas grabadas de Transitous en Viena
 * (`paradas-transporte/data/viena/plan_*.json`), construidos a mano con el modelo propio.
 */
internal object TransitFixtures {
    const val VIENA = "Europe/Vienna"
    const val BRATISLAVA = "Europe/Bratislava"

    val westbahnhof = LatLng(48.1966, 16.3389)
    val meidling = LatLng(48.1748, 16.3335)
    val hauptbahnhof = LatLng(48.1855, 16.3762)
    val stephansplatz = LatLng(48.2085, 16.3731)
    val erdberg = LatLng(48.1913, 16.4136)
    val bratislavaCentro = LatLng(48.1437, 17.1077)

    val u6 = TransitLine("U6", TransitMode.METRO, colorArgb = 0xFF9D6830.toInt())
    val u3 = TransitLine("U3", TransitMode.METRO, colorArgb = 0xFFEF7C00.toInt())
    val tram18 = TransitLine("18", TransitMode.TRANVIA, colorArgb = 0xFFE3000F.toInt())
    val rex = TransitLine("REX 2522", TransitMode.TREN)
    val flixbus = TransitLine("FlixBus 911", TransitMode.AUTOCAR, colorArgb = 0xFF73D700.toInt())
    val bus83 = TransitLine("83", TransitMode.BUS, colorArgb = 0xFF007AB8.toInt())

    fun ms(iso: String): Long = Instant.parse(iso).toEpochMilli()

    fun stop(
        name: String,
        at: LatLng,
        zone: String? = VIENA,
        track: String? = null,
        arrival: TransitTime? = null,
        departure: TransitTime? = null,
    ) = TransitStop(name, at, track, arrival, departure, zone)

    fun walk(from: TransitStop, to: TransitStop, start: String, end: String, m: Double, geometry: List<LatLng>? = null) = WalkLeg(
        from = from,
        to = to,
        startMs = ms(start),
        endMs = ms(end),
        geometry = geometry ?: listOf(from.position, to.position),
        distanceM = m,
    )

    fun ride(
        line: TransitLine,
        headsign: String?,
        from: TransitStop,
        to: TransitStop,
        start: String,
        end: String,
        intermediate: List<TransitStop> = emptyList(),
        cancelled: Boolean = false,
        alerts: List<String> = emptyList(),
        delayMin: Int = 0,
    ): RideLeg {
        val s = ms(start)
        val e = ms(end)
        val dep = TransitTime(s + delayMin * 60_000L, s, realTime = delayMin != 0)
        val arr = TransitTime(e + delayMin * 60_000L, e, realTime = delayMin != 0)
        return RideLeg(
            line = line,
            headsign = headsign,
            from = from.copy(departure = dep),
            to = to.copy(arrival = arr),
            intermediateStops = intermediate,
            startMs = s,
            endMs = e,
            geometry = listOf(from.position) + intermediate.map { it.position } + to.position,
            realTime = delayMin != 0,
            cancelled = cancelled,
            alerts = alerts,
        )
    }

    /** Westbahnhof → Meidling en U6: a pie 3 min › U6 (3 paradas, 4 min) › a pie 5 min. */
    fun urbana(startMin: Int = 26, cancelled: Boolean = false, delayMin: Int = 0): TransitItinerary {
        fun t(m: Int) = Instant.parse("2026-12-27T13:00:00Z").plusSeconds(m * 60L).toString()
        val origen = stop("START", LatLng(48.1975, 16.3370), zone = null)
        val wb = stop("Westbahnhof", westbahnhof, track = "2")
        val md = stop("Bahnhof Meidling", meidling, track = "1")
        val fin = stop("END", LatLng(48.1730, 16.3300), zone = null)
        return TransitItinerary(
            listOf(
                walk(origen, wb, t(startMin), t(startMin + 3), 210.0),
                ride(
                    u6, "Siebenhirten", wb, md, t(startMin + 3), t(startMin + 7),
                    intermediate = listOf(
                        stop("Gumpendorfer Straße", LatLng(48.1905, 16.3376), departure = TransitTime(ms(t(startMin + 4)))),
                        stop("Längenfeldgasse", LatLng(48.1847, 16.3355), departure = TransitTime(ms(t(startMin + 6)))),
                    ),
                    cancelled = cancelled,
                    delayMin = delayMin,
                ),
                walk(md, fin, t(startMin + 7), t(startMin + 12), 350.0),
            ),
        )
    }

    /**
     * Viena → Bratislava (como la primera opción grabada): a pie 6 › U3 › transbordo a pie de 0 min › FlixBus 911 ›
     * transbordo a pie de 4 min › 83 › a pie 2. Horas en UTC; en Viena y Bratislava es UTC+1.
     */
    fun vienaBratislava(): TransitItinerary {
        val origen = stop("START", LatLng(48.2100, 16.3700), zone = null)
        val sp = stop("Wien Stephansplatz", stephansplatz, track = "1")
        val eb = stop("Wien Erdberg", erdberg, track = "1")
        val vib = stop("Vienna Erdberg (Busterminal VIB)", LatLng(48.1911, 16.4140))
        val ein = stop("Bratislava (Einsteinova)", LatLng(48.1340, 17.1180), zone = BRATISLAVA)
        val ps = stop("Pri sade", LatLng(48.1380, 17.1150), zone = BRATISLAVA, track = "A")
        val hn = stop("Hodžovo nám.", bratislavaCentro, zone = BRATISLAVA, track = "C")
        val fin = stop("END", LatLng(48.1440, 17.1080), zone = null)
        return TransitItinerary(
            listOf(
                walk(origen, sp, "2026-12-27T13:55:00Z", "2026-12-27T14:01:00Z", 420.0),
                ride(u3, "Wien Simmering", sp, eb, "2026-12-27T14:01:00Z", "2026-12-27T14:08:00Z"),
                walk(eb, vib, "2026-12-27T14:08:00Z", "2026-12-27T14:08:20Z", 12.0),
                ride(flixbus, "Bratislava (Airport)", vib, ein, "2026-12-27T14:15:00Z", "2026-12-27T15:05:00Z"),
                walk(ein, ps, "2026-12-27T15:05:00Z", "2026-12-27T15:09:00Z", 280.0),
                ride(bus83, "Pri kríži", ps, hn, "2026-12-27T15:12:00Z", "2026-12-27T15:20:00Z"),
                walk(hn, fin, "2026-12-27T15:20:00Z", "2026-12-27T15:22:00Z", 120.0),
            ),
        )
    }
}

/** Repositorio de transporte de pega: apunta cada petición y responde lo que diga [respond]. */
internal class FakeTransitRepository(
    var respond: suspend (TransitPlanRequest) -> Result<TransitPlan> = { Result.success(TransitPlan(emptyList())) },
) : TransitRepository {
    val requests = mutableListOf<TransitPlanRequest>()

    override suspend fun plan(request: TransitPlanRequest): Result<TransitPlan> {
        requests += request
        return respond(request)
    }

    override suspend fun linesAt(stop: TransitStopQuery): Result<List<TransitLine>> = error("el planificador no lo usa")

    override suspend fun departures(stop: TransitStopQuery, limit: Int): Result<List<TransitDeparture>> =
        error("el planificador no lo usa")
}
