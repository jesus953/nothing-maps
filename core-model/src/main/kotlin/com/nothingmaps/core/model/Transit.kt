package com.nothingmaps.core.model

/**
 * Transporte público (pasos 2 y 3 de `coord/TABLERO.md`): líneas de una parada, próximas salidas y rutas
 * puerta a puerta. Los datos salen de Transitous (MOTIS), SOLO cuando el usuario los pide (abrir la ficha
 * de una parada, tocar la pestaña de transporte): nada en segundo plano, nada al mover el mapa.
 *
 * Modelo propio, sin nada del proveedor: quien pinta no sabe de MOTIS.
 */
enum class TransitMode { METRO, TREN, TRANVIA, BUS, AUTOCAR, FERRY, TELEFERICO, OTRO }

/**
 * Una línea tal como la nombra su empresa («U6», «62», «REX 2522», «FlixBus 911»).
 * Los colores son los que publica la empresa (ARGB opaco); null = sin color → chapa gris.
 * Nunca logos: solo el nombre en texto sobre su color.
 */
data class TransitLine(
    val name: String,
    val mode: TransitMode,
    val colorArgb: Int? = null,
    val textColorArgb: Int? = null,
    val agency: String? = null,
    val longName: String? = null,
)

/** Hora de paso: la real si hay tiempo real, y la programada para poder enseñar el retraso. */
data class TransitTime(
    val epochMs: Long,
    val scheduledEpochMs: Long = epochMs,
    val realTime: Boolean = false,
) {
    /** Minutos de retraso (negativo = adelantado); 0 si no hay tiempo real. */
    val delayMin: Int get() = if (!realTime) 0 else Math.floorDiv(epochMs - scheduledEpochMs + 30_000L, 60_000L).toInt()
}

/** Una parada dentro de un trayecto. `zoneId` («Europe/Vienna») es la zona con la que se pinta la hora. */
data class TransitStop(
    val name: String,
    val position: LatLng,
    val track: String? = null,
    val arrival: TransitTime? = null,
    val departure: TransitTime? = null,
    val zoneId: String? = null,
)

sealed interface TransitLeg {
    val from: TransitStop
    val to: TransitStop
    val startMs: Long
    val endMs: Long
    /** Trazado para el mapa; puede venir vacío (transbordo en la misma estación). */
    val geometry: List<LatLng>
    val durationMin: Int get() = Math.floorDiv(endMs - startMs + 30_000L, 60_000L).toInt().coerceAtLeast(0)
}

/** Tramo a pie (hasta la parada, transbordo o desde la última parada). */
data class WalkLeg(
    override val from: TransitStop,
    override val to: TransitStop,
    override val startMs: Long,
    override val endMs: Long,
    override val geometry: List<LatLng>,
    val distanceM: Double,
) : TransitLeg

/** Tramo en un vehículo. `intermediateStops` no incluye ni la subida ni la bajada. */
data class RideLeg(
    val line: TransitLine,
    val headsign: String?,
    override val from: TransitStop,
    override val to: TransitStop,
    val intermediateStops: List<TransitStop>,
    override val startMs: Long,
    override val endMs: Long,
    override val geometry: List<LatLng>,
    val realTime: Boolean = false,
    val cancelled: Boolean = false,
    /** Avisos de la empresa («Horario modificado: obras en…»), ya en texto para enseñar. */
    val alerts: List<String> = emptyList(),
) : TransitLeg

data class TransitItinerary(val legs: List<TransitLeg>) {
    val startMs: Long get() = legs.first().startMs
    val endMs: Long get() = legs.last().endMs
    val durationMin: Int get() = Math.floorDiv(endMs - startMs + 30_000L, 60_000L).toInt().coerceAtLeast(0)
    val rides: List<RideLeg> get() = legs.filterIsInstance<RideLeg>()
    val transfers: Int get() = (rides.size - 1).coerceAtLeast(0)
    val walkM: Double get() = legs.filterIsInstance<WalkLeg>().sumOf { it.distanceM }
}

/**
 * Resultado de pedir rutas. `itineraries` vacío = no hay conexión en transporte público entre esos dos
 * puntos a esa hora, o la zona no está cubierta (no es un error). Los cursores sirven para «más tarde» /
 * «más temprano» sin repetir resultados.
 */
data class TransitPlan(
    val itineraries: List<TransitItinerary>,
    val laterCursor: String? = null,
    val earlierCursor: String? = null,
)

data class TransitPlanRequest(
    val from: LatLng,
    val to: LatLng,
    /** null = ahora. */
    val timeEpochMs: Long? = null,
    /** true = `timeEpochMs` es la hora de llegada deseada. */
    val arriveBy: Boolean = false,
    /** Cursor de una respuesta anterior (más tarde / más temprano). */
    val cursor: String? = null,
)

/** La parada por la que se pregunta: la posición y el nombre que trae el mapa, y qué tipo de parada es. */
data class TransitStopQuery(
    val position: LatLng,
    val name: String?,
    val category: PoiCategory,
)

/** Una salida del panel de la parada. */
data class TransitDeparture(
    val line: TransitLine,
    val headsign: String?,
    val time: TransitTime,
    val track: String? = null,
    val stopName: String? = null,
    val zoneId: String? = null,
    val cancelled: Boolean = false,
)

/**
 * Las tres preguntas de transporte. Todas son de red, bajo demanda y con caché corta en la implementación.
 * `Result.failure` = sin red o servidor caído (se ofrece reintentar); lista vacía = sin datos para esa
 * parada o esa zona (no se enseña la sección; no es un error).
 */
interface TransitRepository {
    suspend fun plan(request: TransitPlanRequest): Result<TransitPlan>

    /** Líneas que paran en esa parada o estación, ya agrupadas (una por línea, no por sentido) y ordenadas. */
    suspend fun linesAt(stop: TransitStopQuery): Result<List<TransitLine>>

    /** Próximas salidas, ordenadas por hora. */
    suspend fun departures(stop: TransitStopQuery, limit: Int = 12): Result<List<TransitDeparture>>
}
