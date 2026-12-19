package com.nothingmaps.core.model

/** Tipos de radar (plan-radares-voz.md §1): fijo de velocidad, tramo de velocidad media y de semáforo en rojo. */
enum class SpeedCameraKind { FIJO, TRAMO, SEMAFORO }

/**
 * Un radar de la base fusionada (DGT + Catalunya + OSM, `tools/radares/build_radars.py`). [limitKmh] y [bearingDeg]
 * solo si la fuente los da; [end] es el fin del tramo (solo [SpeedCameraKind.TRAMO]; [position] es el inicio).
 */
data class SpeedCamera(
    val position: LatLng,
    val kind: SpeedCameraKind,
    val limitKmh: Int? = null,
    val bearingDeg: Int? = null,
    val end: LatLng? = null,
)

interface SpeedCameraRepository {
    /** Radares dentro del rectángulo (para proyectarlos sobre una ruta o pintarlos en el mapa). */
    suspend fun inBounds(south: Double, west: Double, north: Double, east: Double): List<SpeedCamera>
}

/**
 * Aviso de radar vigente para la navegación (píldora bajo la tarjeta de maniobra y mapa). [distanceM] hasta el radar
 * (o hasta el fin del tramo si [inSection]); [limitKmh] del radar o, si no lo trae, el de la vía en ese punto.
 */
data class RadarAlert(
    val kind: SpeedCameraKind,
    val distanceM: Double,
    val limitKmh: Int?,
    val overLimit: Boolean,
    val inSection: Boolean = false,
    val sectionAverageKmh: Int? = null,
)

/** Lo que hay que decir en voz alta (frases de Hera en `core-ui/res/raw/hera_*`). */
sealed interface RadarVoiceCue {
    /** [bucketM]: 300, 500 u 800 (la frase grabada más cercana a la distancia real). */
    data class Approaching(val kind: SpeedCameraKind, val bucketM: Int, val limitKmh: Int?) : RadarVoiceCue
    data class SectionStart(val limitKmh: Int?) : RadarVoiceCue
    data object SectionEnd : RadarVoiceCue
    data object OverLimit : RadarVoiceCue
}
