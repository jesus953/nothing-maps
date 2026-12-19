package com.nothingmaps.core.domain.trips

import com.nothingmaps.core.domain.Polyline6
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.TripHistoryRepository
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * [TripHistoryRepository] en un fichero JSON (D-41): pocos viajes y pequeños (la traza va en polyline6, ~6 bytes por
 * punto), así que se lee entero la primera vez, se guarda en memoria y se reescribe entero en cada cambio.
 *
 * - Escritura atómica: fichero temporal + `move` con reemplazo, para no dejar el historial a medias si la app muere
 *   escribiendo.
 * - Si el fichero no se puede leer (corrupto o de un formato futuro), se aparta como `*.corrupto-<ms>` y se empieza
 *   vacío: no se pierde (se puede recuperar a mano) y la app sigue funcionando.
 *
 * Puro JVM (sin Android): el binding de `:app` le pasa `filesDir/trips/history.json`.
 */
class JsonFileTripHistoryRepository(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TripHistoryRepository {

    private val mutex = Mutex()
    private val cache = MutableStateFlow<List<SavedTrip>?>(null)

    override fun trips(): Flow<List<SavedTrip>> = flow {
        ensureLoaded()
        emitAll(cache.filterNotNull())
    }

    override suspend fun get(id: String): SavedTrip? = ensureLoaded().firstOrNull { it.id == id }

    override suspend fun save(trip: SavedTrip) = mutate { trips -> listOf(trip) + trips.filterNot { it.id == trip.id } }

    override suspend fun delete(id: String) = mutate { trips -> trips.filterNot { it.id == id } }

    private suspend fun ensureLoaded(): List<SavedTrip> {
        cache.value?.let { return it }
        return mutex.withLock { cache.value ?: withContext(io) { read() }.also { cache.value = it } }
    }

    private suspend fun mutate(change: (List<SavedTrip>) -> List<SavedTrip>) {
        mutex.withLock {
            val current = cache.value ?: withContext(io) { read() }
            val updated = change(current).sortedByDescending { it.endedAtMs }
            withContext(io) { write(updated) }
            cache.value = updated
        }
    }

    private fun read(): List<SavedTrip> {
        if (!file.exists()) return emptyList()
        return try {
            val stored = json.decodeFromString(TripFileDto.serializer(), file.readText())
            stored.trips.map { it.toModel() }.sortedByDescending { it.endedAtMs }
        } catch (e: Exception) {
            // Corrupto o ilegible: se aparta (no se borra) y se sigue con el historial vacío.
            file.renameTo(File(file.parentFile, "${file.name}.corrupto-${System.currentTimeMillis()}"))
            emptyList()
        }
    }

    private fun write(trips: List<SavedTrip>) {
        val dir = file.absoluteFile.parentFile ?: throw IOException("Sin carpeta para $file")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("No se pudo crear $dir")
        val tmp = File(dir, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(TripFileDto.serializer(), TripFileDto(VERSION, trips.map { it.toDto() })))
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        const val VERSION = 1
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

/**
 * [TripSummary] de una sesión terminada → [SavedTrip] con la traza completa en polyline6 (sin simplificar). La hora
 * de inicio se deduce de [endedAtMs] y del tiempo transcurrido: el recorder no usa el reloj de pared.
 */
fun TripSummary.toSavedTrip(
    id: String,
    mode: TravelMode,
    endedAtMs: Long,
    arrived: Boolean,
    destinationName: String?,
    elevation: ElevationProfile? = null,
): SavedTrip = SavedTrip(
    id = id,
    mode = mode,
    startedAtMs = endedAtMs - (elapsedS * 1_000).toLong(),
    endedAtMs = endedAtMs,
    arrived = arrived,
    destinationName = destinationName,
    trackPolyline6 = Polyline6.encode(track),
    distanceM = distanceM,
    movingTimeS = movingTimeS,
    elapsedS = elapsedS,
    avgSpeedKmh = avgSpeedKmh,
    maxSpeedKmh = maxSpeedKmh,
    elevation = elevation,
)

/** La traza guardada, decodificada. */
val SavedTrip.track: List<LatLng> get() = Polyline6.decode(trackPolyline6)

// ---- Formato del fichero (versión 1). Separado del modelo para que el modelo pueda cambiar sin romper lo guardado. --

@Serializable
private data class TripFileDto(val version: Int, val trips: List<SavedTripDto>)

@Serializable
private data class SavedTripDto(
    val id: String,
    val mode: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val arrived: Boolean,
    val destinationName: String? = null,
    val track: String,
    val distanceM: Double,
    val movingTimeS: Double,
    val elapsedS: Double,
    val avgSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val elevation: ElevationDto? = null,
    val savedName: String? = null,   // F8a (D-47); ausente en el JSON antiguo de D-41 → null
)

@Serializable
private data class ElevationDto(
    val distancesM: List<Double>,
    val heightsM: List<Double>,
    val minM: Double,
    val maxM: Double,
    val ascentM: Double,
    val descentM: Double,
    val maxGradePct: Double,
)

private fun SavedTrip.toDto() = SavedTripDto(
    id = id,
    mode = mode.name,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    arrived = arrived,
    destinationName = destinationName,
    track = trackPolyline6,
    distanceM = distanceM,
    movingTimeS = movingTimeS,
    elapsedS = elapsedS,
    avgSpeedKmh = avgSpeedKmh,
    maxSpeedKmh = maxSpeedKmh,
    elevation = elevation?.let { e ->
        ElevationDto(e.samples.map { it.distanceM }, e.samples.map { it.elevationM }, e.minM, e.maxM, e.ascentM, e.descentM, e.maxGradePct)
    },
    savedName = savedName,
)

private fun SavedTripDto.toModel() = SavedTrip(
    id = id,
    mode = TravelMode.valueOf(mode),
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    arrived = arrived,
    destinationName = destinationName,
    trackPolyline6 = track,
    distanceM = distanceM,
    movingTimeS = movingTimeS,
    elapsedS = elapsedS,
    avgSpeedKmh = avgSpeedKmh,
    maxSpeedKmh = maxSpeedKmh,
    elevation = elevation?.let { e ->
        ElevationProfile(
            samples = e.distancesM.zip(e.heightsM) { d, h -> ElevationSample(d, h) },
            minM = e.minM,
            maxM = e.maxM,
            ascentM = e.ascentM,
            descentM = e.descentM,
            maxGradePct = e.maxGradePct,
        )
    },
    savedName = savedName,
)
