package com.nothingmaps.feature.place

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TransitDeparture
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitPlan
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitRepository
import com.nothingmaps.core.model.TransitStopQuery
import com.nothingmaps.core.model.TransitTime
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred

/**
 * Repositorio de transporte falso: cuenta las preguntas (para comprobar que solo se pregunta cuando toca) y, con
 * [gate], las deja colgadas hasta que el test las suelta (estado «cargando»).
 */
internal class FakeTransit(
    var lines: Result<List<TransitLine>> = Result.success(emptyList()),
    var departures: Result<List<TransitDeparture>> = Result.success(emptyList()),
) : TransitRepository {
    var linesCalls = 0
    var departuresCalls = 0
    var planCalls = 0
    var lastQuery: TransitStopQuery? = null
    var lastLimit: Int? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun plan(request: TransitPlanRequest): Result<TransitPlan> {
        planCalls++
        return Result.success(TransitPlan(emptyList()))
    }

    override suspend fun linesAt(stop: TransitStopQuery): Result<List<TransitLine>> {
        linesCalls++
        lastQuery = stop
        gate?.await()
        return lines
    }

    override suspend fun departures(stop: TransitStopQuery, limit: Int): Result<List<TransitDeparture>> {
        departuresCalls++
        lastQuery = stop
        lastLimit = limit
        gate?.await()
        return departures
    }

    val calls: Int get() = linesCalls + departuresCalls + planCalls
}

/** Datos inventados con la forma de las respuestas grabadas en Rennweg (Viena). */
internal object TransitFixtures {
    const val VIENNA = "Europe/Vienna"
    val rennweg = LatLng(48.19559, 16.38342)

    /** Sábado 27-dic-2026, 13:30 UTC = 14:30 en Viena. */
    val now: Long = Instant.parse("2026-12-27T13:30:00Z").toEpochMilli()

    val tramO = TransitLine("O", TransitMode.TRANVIA, 0xFFC4161C.toInt())
    val tram71 = TransitLine("71", TransitMode.TRANVIA, 0xFFC4161C.toInt())
    val bus77A = TransitLine("77A", TransitMode.BUS, 0xFF00539F.toInt())
    val s7 = TransitLine("S7", TransitMode.TREN, 0xFF0A79C1.toInt())
    val u3 = TransitLine("U3", TransitMode.METRO, 0xFFEE7D00.toInt())

    fun at(minutesFromNow: Int): Long = now + minutesFromNow * 60_000L

    fun departure(
        line: TransitLine,
        minutesFromNow: Int,
        headsign: String? = "Börse",
        track: String? = null,
        delayMin: Int = 0,
        realTime: Boolean = delayMin != 0,
        cancelled: Boolean = false,
        zoneId: String? = VIENNA,
    ): TransitDeparture {
        val scheduled = at(minutesFromNow)
        return TransitDeparture(
            line = line,
            headsign = headsign,
            time = TransitTime(epochMs = scheduled + delayMin * 60_000L, scheduledEpochMs = scheduled, realTime = realTime),
            track = track,
            stopName = "Rennweg",
            zoneId = zoneId,
            cancelled = cancelled,
        )
    }
}
