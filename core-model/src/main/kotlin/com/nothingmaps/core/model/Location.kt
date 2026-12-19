package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

data class LocationFix(
    val position: LatLng,
    val accuracyM: Float,
    val bearingDeg: Float?,      // rumbo GPS (null si parado)
    val speedMps: Float?,
    val timeMs: Long,            // tiempo del fix: el motor NUNCA usa el reloj de pared
)

interface LocationProvider {
    fun fixes(intervalMs: Long = 1_000): Flow<LocationFix>   // frío: pide actualizaciones mientras se recolecta
    fun compassHeading(): Flow<Float>                          // 0..360, cono del puck
    suspend fun lastKnown(): LocationFix?
    fun hasPermission(): Boolean
}
