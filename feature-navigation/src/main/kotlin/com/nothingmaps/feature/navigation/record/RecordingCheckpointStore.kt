package com.nothingmaps.feature.navigation.record

import com.nothingmaps.core.domain.Polyline6
import com.nothingmaps.core.domain.navigation.TripRecorderSnapshot
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Grabación en curso guardada en disco (cada ~30 s y al pausar/reanudar), para recuperarla si el sistema mata el
 * proceso: [activeMs] es el tiempo activo hasta [savedAtMs]; [recorder] la traza y los contadores (null si aún no
 * había fixes).
 */
data class RecordingCheckpoint(
    val mode: TravelMode,
    val startedAtMs: Long,
    val activeMs: Long,
    val paused: Boolean,
    val savedAtMs: Long,
    val recorder: TripRecorderSnapshot?,
) {
    val distanceM: Double get() = recorder?.distanceM ?: 0.0
}

/**
 * Un solo fichero JSON (`filesDir/recording/checkpoint.json`), escrito de forma atómica (temporal + `move`). Si no se
 * puede leer, se trata como si no hubiera nada (una grabación a medias no merece bloquear la app). Puro JVM.
 */
class RecordingCheckpointStore(private val file: File) {

    fun load(): RecordingCheckpoint? = try {
        if (file.exists()) json.decodeFromString(CheckpointDto.serializer(), file.readText()).toModel() else null
    } catch (e: Exception) {
        null
    }

    fun save(checkpoint: RecordingCheckpoint) {
        try {
            val dir = file.absoluteFile.parentFile ?: return
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(CheckpointDto.serializer(), checkpoint.toDto()))
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            // Disco lleno o sin permisos: la grabación sigue en memoria; solo se pierde la red de seguridad.
        }
    }

    fun clear() {
        file.delete()
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class CheckpointDto(
    val mode: String,
    val startedAtMs: Long,
    val activeMs: Long,
    val paused: Boolean,
    val savedAtMs: Long,
    val recorder: RecorderDto? = null,
)

@Serializable
private data class RecorderDto(
    val track: String,
    val distanceM: Double,
    val movingTimeMs: Long,
    val maxSpeedMps: Double,
    val pausedMs: Long,
    val firstTimeMs: Long,
    val lastTimeMs: Long,
    val lastLat: Double,
    val lastLon: Double,
    val anchorLat: Double,
    val anchorLon: Double,
    val paused: Boolean,
)

private fun RecordingCheckpoint.toDto() = CheckpointDto(
    mode = mode.name,
    startedAtMs = startedAtMs,
    activeMs = activeMs,
    paused = paused,
    savedAtMs = savedAtMs,
    recorder = recorder?.let { r ->
        RecorderDto(
            track = Polyline6.encode(r.track),
            distanceM = r.distanceM,
            movingTimeMs = r.movingTimeMs,
            maxSpeedMps = r.maxSpeedMps,
            pausedMs = r.pausedMs,
            firstTimeMs = r.firstTimeMs,
            lastTimeMs = r.lastTimeMs,
            lastLat = r.lastPosition.lat,
            lastLon = r.lastPosition.lon,
            anchorLat = r.anchor.lat,
            anchorLon = r.anchor.lon,
            paused = r.paused,
        )
    },
)

private fun CheckpointDto.toModel() = RecordingCheckpoint(
    mode = TravelMode.valueOf(mode),
    startedAtMs = startedAtMs,
    activeMs = activeMs,
    paused = paused,
    savedAtMs = savedAtMs,
    recorder = recorder?.let { r ->
        TripRecorderSnapshot(
            track = Polyline6.decode(r.track),
            distanceM = r.distanceM,
            movingTimeMs = r.movingTimeMs,
            maxSpeedMps = r.maxSpeedMps,
            pausedMs = r.pausedMs,
            firstTimeMs = r.firstTimeMs,
            lastTimeMs = r.lastTimeMs,
            lastPosition = LatLng(r.lastLat, r.lastLon),
            anchor = LatLng(r.anchorLat, r.anchorLon),
            paused = r.paused,
        )
    },
)
