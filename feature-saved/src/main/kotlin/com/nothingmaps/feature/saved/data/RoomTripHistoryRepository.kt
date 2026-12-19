package com.nothingmaps.feature.saved.data

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.core.domain.trips.JsonFileTripHistoryRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Implementación Room de [TripHistoryRepository] (D-42) con migración perezosa del JSON de D-41 (D-43):
 * la primera vez que se usa alguno de sus métodos, [JsonTripsMigrator] intenta pasar el historial a Room.
 * Mientras no haya terminado con éxito, [trips] y [get] devuelven Room ∪ JSON (por id, gana Room), así el
 * cliente nunca ve desaparecer un viaje aunque la migración falle.
 */
@Singleton
class RoomTripHistoryRepository @Inject constructor(
    private val tripsDao: TripsDao,
    private val migrator: JsonTripsMigrator,
    private val legacyJsonRepo: JsonFileTripHistoryRepository,
) : TripHistoryRepository {

    private val migrationMutex = Mutex()
    @Volatile private var migrationAttempted = false

    private suspend fun ensureMigrated() {
        if (migrationAttempted) return
        migrationMutex.withLock {
            if (migrationAttempted) return@withLock
            runCatching { migrator.migrateIfNeeded() }
            migrationAttempted = true
        }
    }

    override fun trips(): Flow<List<SavedTrip>> = flow {
        ensureMigrated()
        emitAll(
            combine(tripsDao.observeAll(), legacyJsonRepo.trips()) { roomRows, jsonTrips ->
                val byId = LinkedHashMap<String, SavedTrip>()
                jsonTrips.forEach { byId[it.id] = it }
                roomRows.forEach { byId[it.id] = it.toDomain() }   // Room gana si hay el mismo id
                byId.values.sortedByDescending { it.endedAtMs }
            },
        )
    }

    override suspend fun get(id: String): SavedTrip? {
        ensureMigrated()
        return tripsDao.get(id)?.toDomain() ?: legacyJsonRepo.get(id)
    }

    override suspend fun save(trip: SavedTrip) {
        ensureMigrated()
        tripsDao.upsert(trip.toEntity())
    }

    override suspend fun delete(id: String) {
        ensureMigrated()
        tripsDao.delete(id)
        // Mientras la migración no haya terminado con éxito, trips()/get() siguen leyendo Room ∪ JSON (D-43): si
        // solo se borra en Room, el viaje reaparece desde el JSON antiguo. Una vez migrado (fichero renombrado)
        // legacyJsonRepo ya no tiene nada que borrar, así que no hace falta tocarlo (y evita recrear el fichero).
        if (!migrator.isMigrated()) {
            legacyJsonRepo.delete(id)
        }
    }
}

@Serializable
private data class RoomElevationDto(
    val distancesM: List<Double>,
    val heightsM: List<Double>,
    val minM: Double,
    val maxM: Double,
    val ascentM: Double,
    val descentM: Double,
    val maxGradePct: Double,
)

private val tripJson = Json { ignoreUnknownKeys = true }

internal fun TripEntity.toDomain(): SavedTrip = SavedTrip(
    id = id,
    mode = TravelMode.valueOf(mode),
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    arrived = arrived,
    destinationName = destinationName,
    trackPolyline6 = trackPolyline6,
    distanceM = distanceM,
    movingTimeS = movingTimeS,
    elapsedS = elapsedS,
    avgSpeedKmh = avgSpeedKmh,
    maxSpeedKmh = maxSpeedKmh,
    elevation = elevationJson?.let { json ->
        val dto = tripJson.decodeFromString(RoomElevationDto.serializer(), json)
        ElevationProfile(
            samples = dto.distancesM.zip(dto.heightsM) { d, h -> ElevationSample(d, h) },
            minM = dto.minM, maxM = dto.maxM, ascentM = dto.ascentM, descentM = dto.descentM, maxGradePct = dto.maxGradePct,
        )
    },
    savedName = savedName,
)

internal fun SavedTrip.toEntity(): TripEntity = TripEntity(
    id = id,
    mode = mode.name,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    arrived = arrived,
    destinationName = destinationName,
    trackPolyline6 = trackPolyline6,
    distanceM = distanceM,
    movingTimeS = movingTimeS,
    elapsedS = elapsedS,
    avgSpeedKmh = avgSpeedKmh,
    maxSpeedKmh = maxSpeedKmh,
    elevationJson = elevation?.let { e ->
        tripJson.encodeToString(
            RoomElevationDto.serializer(),
            RoomElevationDto(e.samples.map { it.distanceM }, e.samples.map { it.elevationM }, e.minM, e.maxM, e.ascentM, e.descentM, e.maxGradePct),
        )
    },
    savedName = savedName,
)
