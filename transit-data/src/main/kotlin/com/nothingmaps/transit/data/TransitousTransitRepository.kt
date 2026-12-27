package com.nothingmaps.transit.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TransitDeparture
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitPlan
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitRepository
import com.nothingmaps.core.model.TransitStopQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import retrofit2.HttpException
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [TransitRepository] sobre Transitous (MOTIS v6). Todo bajo demanda: cada llamada es un toque del usuario; aquí no
 * hay temporizadores ni refrescos. A la red solo van coordenadas, la hora y el idioma del móvil (para avisos y
 * nombres traducidos).
 *
 * Caché en memoria: el casado parada → id y las líneas duran la sesión; rutas y salidas, unos segundos (lo justo
 * para no repetir la petición al girar la pantalla). Los fallos no se guardan.
 *
 * Errores: `Result.failure` solo si no hay red o el servidor falla (5xx, 408, 429), con la excepción original
 * (`IOException`/`HttpException`). Zona sin cobertura, parada sin casar o una respuesta 4xx del servidor = éxito con
 * lista vacía: reintentar no lo arreglaría.
 */
@Singleton
class TransitousTransitRepository internal constructor(
    private val api: MotisApi,
    private val now: () -> Long,
    private val language: () -> String?,
) : TransitRepository {

    @Inject
    constructor(api: MotisApi) : this(api, System::currentTimeMillis, { Locale.getDefault().language.takeIf { it.isNotBlank() } })

    private val planCache = TtlLruCache<String, TransitPlan>(PLAN_CACHE_SIZE, PLAN_TTL_MS, now)
    private val departuresCache = TtlLruCache<String, List<TransitDeparture>>(DEPARTURES_CACHE_SIZE, DEPARTURES_TTL_MS, now)
    private val matchCache = TtlLruCache<String, StopMatch>(STOP_CACHE_SIZE, TtlLruCache.SESSION, now)
    private val linesCache = TtlLruCache<String, List<TransitLine>>(STOP_CACHE_SIZE, TtlLruCache.SESSION, now)

    // ---- rutas ----

    override suspend fun plan(request: TransitPlanRequest): Result<TransitPlan> = guard(empty = TransitPlan(emptyList())) {
        val lang = language()
        val key = "$lang|${coord(request.from)}|${coord(request.to)}|${request.timeEpochMs}|${request.arriveBy}|${request.cursor}"
        planCache.get(key) ?: withRetry {
            api.plan(
                fromPlace = coord(request.from),
                toPlace = coord(request.to),
                time = request.timeEpochMs?.let(::iso),
                arriveBy = request.arriveBy.takeIf { it },
                pageCursor = request.cursor?.takeIf { it.isNotBlank() },
                numItineraries = NUM_ITINERARIES,
                // Transbordos sin trazado ni pasos: la respuesta pesa bastante menos y su distancia se estima.
                detailedTransfers = false,
                transitModes = TransitMappers.PLAN_TRANSIT_MODES,
                language = lang,
            )
        }.let(TransitMappers::plan).also { planCache.put(key, it) }
    }

    // ---- líneas de una parada ----

    override suspend fun linesAt(stop: TransitStopQuery): Result<List<TransitLine>> = guard(empty = emptyList()) {
        TransitStopMatcher.kind(stop.category) ?: return@guard emptyList()
        val lang = language()
        val key = "$lang|${stopKey(stop)}"
        linesCache.get(key)?.let { return@guard it }
        val match = match(stop)
        val response = byMatch(stop, match) { m ->
            when (m) {
                is StopMatch.ById -> api.stop(m.stopId, null, null, null, lang)
                is StopMatch.ByCenter -> api.stop(null, coord(m.center), m.radiusM, m.exactRadius, lang)
            }
        }
        val lines = response?.let { TransitMappers.lines(it, TransitStopMatcher.preferredModes(stop.category)) }.orEmpty()
        linesCache.put(key, lines)
        lines
    }

    // ---- próximas salidas ----

    override suspend fun departures(stop: TransitStopQuery, limit: Int): Result<List<TransitDeparture>> =
        guard(empty = emptyList()) {
            TransitStopMatcher.kind(stop.category) ?: return@guard emptyList()
            if (limit <= 0) return@guard emptyList()
            val lang = language()
            val key = "$lang|${stopKey(stop)}|$limit"
            departuresCache.get(key)?.let { return@guard it }
            val match = match(stop)
            // Se pide algo más de lo que se enseña: hay duplicados entre feeds y llegadas finales que se quitan.
            val n = (limit + limit / 2 + 2).coerceAtMost(MAX_STOPTIMES)
            val modes = if (match.isStation) TransitStopMatcher.stoptimesModes(stop.category) else null
            var list = fetchDepartures(stop, match, n, modes, lang)
            // Una estación casada como «de tren» puede no tener trenes en el feed (o ser solo de metro): sin filtro.
            if (list.isEmpty() && modes != null) list = fetchDepartures(stop, match, n, null, lang)
            list.take(limit).also { departuresCache.put(key, it) }
        }

    private suspend fun fetchDepartures(
        stop: TransitStopQuery,
        match: StopMatch,
        n: Int,
        modes: String?,
        lang: String?,
    ): List<TransitDeparture> {
        val response = byMatch(stop, match) { m ->
            when (m) {
                is StopMatch.ById -> api.stoptimes(m.stopId, null, null, null, n, modes, false, lang)
                is StopMatch.ByCenter -> api.stoptimes(null, coord(m.center), m.radiusM, m.exactRadius, n, modes, false, lang)
            }
        }
        return response?.let(TransitMappers::departures).orEmpty()
    }

    // ---- casado de la parada ----

    private suspend fun match(stop: TransitStopQuery): StopMatch {
        val key = stopKey(stop)
        matchCache.get(key)?.let { return it }
        val kind = TransitStopMatcher.kind(stop.category) ?: TransitStopMatcher.Kind.PARADA
        val r = TransitStopMatcher.searchRadiusM(kind)
        val dLat = r / M_PER_DEG_LAT
        val dLon = r / (M_PER_DEG_LAT * Math.cos(Math.toRadians(stop.position.lat)).coerceAtLeast(0.01))
        val min = LatLng(stop.position.lat - dLat, stop.position.lon - dLon)
        val max = LatLng(stop.position.lat + dLat, stop.position.lon + dLon)
        val places = try {
            withRetry { api.mapStops(coord(min), coord(max), null) }
        } catch (e: HttpException) {
            if (isServerFailure(e)) {
                // map/stops caído: plan B por centro y radio, sin guardarlo (la próxima vez se vuelve a casar).
                return TransitStopMatcher.fallback(stop, kind)
            }
            emptyList()
        }
        return TransitStopMatcher.match(stop, TransitStopMatcher.candidates(places)).also { matchCache.put(key, it) }
    }

    /**
     * Pregunta con lo casado; si el id ya no existe (404: los ids cambian al renovarse los feeds) se olvida el
     * casado y se repite por centro y radio. null = el servidor no tiene nada que decir (4xx).
     */
    private suspend fun <T> byMatch(stop: TransitStopQuery, match: StopMatch, call: suspend (StopMatch) -> T): T? = try {
        withRetry { call(match) }
    } catch (e: HttpException) {
        if (isServerFailure(e)) throw e
        if (match is StopMatch.ById) {
            matchCache.remove(stopKey(stop))
            val kind = if (match.isStation) TransitStopMatcher.Kind.ESTACION else TransitStopMatcher.Kind.PARADA
            // En una parada, el centro es la casada (no la del mapa): así no entra la acera de enfrente.
            val center = if (match.isStation) stop.position else match.anchor
            val planB = TransitStopMatcher.fallback(stop, kind).copy(center = center)
            try {
                withRetry { call(planB) }
            } catch (e2: HttpException) {
                if (isServerFailure(e2)) throw e2
                null
            }
        } else {
            null
        }
    }

    // ---- red: reintentos y errores ----

    /** Ejecuta [block]; red caída o servidor caído → failure; un 4xx que se escapa → [empty]. */
    private suspend fun <T> guard(empty: T, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        if (isServerFailure(e)) Result.failure(e) else Result.success(empty)
    } catch (e: IOException) {
        Result.failure(e)
    } catch (e: Exception) {
        // Respuesta que no se puede leer (JSON roto) = fallo del servidor, se ofrece reintentar.
        Result.failure(e)
    }

    private fun isServerFailure(e: HttpException): Boolean = e.code() >= 500 || e.code() == 408 || e.code() == 429

    /** Un reintento con espera para fallos transitorios; sin reintento si no hay red o es un 4xx. */
    private suspend fun <T> withRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: UnknownHostException) {
                throw e
            } catch (e: HttpException) {
                if (!isServerFailure(e) || e.code() == 429 || ++attempt >= MAX_ATTEMPTS) throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (++attempt >= MAX_ATTEMPTS) throw e
            }
            delay(RETRY_DELAY_MS * attempt)
        }
    }

    // ---- utilidades ----

    /** Clave de una parada: posición a ~1 m, nombre y categoría (no se guarda ni sale del proceso). */
    private fun stopKey(stop: TransitStopQuery): String =
        "${coord5(stop.position)}|${stop.category.name}|${stop.name.orEmpty()}"

    private fun coord(p: LatLng): String = String.format(Locale.ROOT, "%.6f,%.6f", p.lat, p.lon)

    private fun coord5(p: LatLng): String = String.format(Locale.ROOT, "%.5f,%.5f", p.lat, p.lon)

    private fun iso(epochMs: Long): String = Instant.ofEpochMilli(epochMs).truncatedTo(ChronoUnit.SECONDS).toString()

    internal companion object {
        const val NUM_ITINERARIES = 5
        const val MAX_STOPTIMES = 60
        const val MAX_ATTEMPTS = 2
        const val RETRY_DELAY_MS = 600L
        const val PLAN_TTL_MS = 30_000L
        const val DEPARTURES_TTL_MS = 20_000L
        const val PLAN_CACHE_SIZE = 12
        const val DEPARTURES_CACHE_SIZE = 24
        const val STOP_CACHE_SIZE = 200
        const val M_PER_DEG_LAT = 111_320.0
    }
}
