package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.domain.trips.toSavedTrip
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import java.util.UUID
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sesión de navegación terminada: [last] es el último estado activo del motor (la pantalla lo congela bajo el
 * resumen); [showSummary] si se llegó o se hicieron ≥ 200 m (entonces [trip] se guardó en el historial).
 */
data class FinishedNavigation(
    val sessionId: Long,
    val arrived: Boolean,
    val last: NavigationState,
    val summary: TripSummary,
    val showSummary: Boolean,
    val trip: SavedTrip?,
    val elevation: Deferred<ElevationProfile?>?,
)

/**
 * Fin de una sesión de navegación sin depender de la pantalla (revisión: al quitar la app de recientes, la llegada
 * no paraba el GPS ni guardaba el viaje). Lo alimenta el controlador singleton con cada estado del motor
 * ([onEngineState], desde el alcance de la aplicación): al llegar, para la sesión y archiva el viaje. «Cerrar», «Salir»
 * de la notificación o el coche llaman a [finish] con `arrived = false`. Idempotente por sesión: la pantalla, si
 * existe, pide el mismo resultado ([finished]) para enseñar el resumen, sin archivar dos veces.
 */
class NavigationTripFinisher(
    private val summary: () -> TripSummary,
    private val archive: (SavedTrip, List<LatLng>, Boolean) -> Deferred<ElevationProfile?>?,
    private val stopSession: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val lock = Any()
    private var sessionId = 0L
    private var lastActive: NavigationState? = null

    private val _finished = MutableStateFlow<FinishedNavigation?>(null)
    val finished: StateFlow<FinishedNavigation?> = _finished.asStateFlow()

    /** Sesión nueva (antes de arrancar el motor). */
    fun onStart() = synchronized(lock) {
        sessionId++
        lastActive = null
        _finished.value = null
    }

    fun onEngineState(state: NavigationState) {
        val arrived = synchronized(lock) {
            if (sessionId == 0L || isFinished()) return
            when {
                state.arrived -> {
                    lastActive = state
                    true
                }
                state.phase != NavPhase.INACTIVA -> {
                    lastActive = state
                    false
                }
                else -> false
            }
        }
        if (arrived) finish(arrived = true)
    }

    /**
     * Termina la sesión en curso: para el motor y el servicio y, si hay resumen, guarda el viaje. Devuelve el
     * resultado (el mismo si ya se había terminado) o null si esta sesión nunca llegó a navegar.
     */
    fun finish(arrived: Boolean): FinishedNavigation? {
        val result = synchronized(lock) {
            _finished.value?.takeIf { it.sessionId == sessionId }?.let { return it }
            val last = lastActive ?: return null
            val trip = summary()
            val show = arrived || trip.distanceM >= TRIP_SUMMARY_MIN_DISTANCE_M
            val saved = if (show) {
                trip.toSavedTrip(
                    id = newId(),
                    mode = last.mode,
                    endedAtMs = clock(),
                    arrived = arrived,
                    destinationName = last.route?.destination?.name,
                )
            } else {
                null
            }
            val elevation = saved?.let { archive(it, trip.track, last.mode != TravelMode.COCHE && trip.track.size >= 2) }
            FinishedNavigation(sessionId, arrived, last, trip, show, saved, elevation).also { _finished.value = it }
        }
        stopSession()
        return result
    }

    private fun isFinished(): Boolean = _finished.value?.sessionId == sessionId
}
