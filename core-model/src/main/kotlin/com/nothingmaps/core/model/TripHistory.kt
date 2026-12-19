package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

/**
 * Viaje terminado y guardado en el móvil (D-41), materia prima de «Rutas guardadas» e historial (§9.8, F8).
 * [trackPolyline6] es la traza REAL recorrida, completa (filtrada de ruido, sin simplificar), en polyline6 como las
 * rutas de Valhalla (`Polyline6`). Fechas en epoch ms del reloj de pared. [elevation] solo si llegó la altimetría de la
 * traza (bici y a pie). Estadísticas como las de la hoja de resumen (`TripSummary`).
 */
data class SavedTrip(
    val id: String,
    val mode: TravelMode,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val arrived: Boolean,
    val destinationName: String?,
    val trackPolyline6: String,
    val distanceM: Double,
    val movingTimeS: Double,
    val elapsedS: Double,
    val avgSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val elevation: ElevationProfile? = null,
    /** F8a (D-47): null = solo historial; con nombre = «ruta guardada» en la pestaña Rutas. Valor por defecto para
     *  que el JSON antiguo de D-41 (sin este campo) se lea igual. Se pone con `save(trip.copy(savedName = …))`. */
    val savedName: String? = null,
)

/**
 * Historial de viajes terminados (D-41). Hoy lo implementa un fichero JSON en `filesDir`
 * (`JsonFileTripHistoryRepository`); F8 puede cambiarlo por Room sin tocar a quien lo usa.
 */
interface TripHistoryRepository {
    /** Todos los viajes, del más reciente al más antiguo (por [SavedTrip.endedAtMs]). Emite en cada cambio. */
    fun trips(): Flow<List<SavedTrip>>

    suspend fun get(id: String): SavedTrip?

    /** Inserta o sustituye (mismo [SavedTrip.id]): así se añade la altimetría cuando llega después. */
    suspend fun save(trip: SavedTrip)

    suspend fun delete(id: String)
}
