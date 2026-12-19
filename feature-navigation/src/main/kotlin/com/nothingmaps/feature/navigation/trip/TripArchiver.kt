package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.feature.navigation.service.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * Guarda cada viaje terminado en el historial (D-41) en el alcance de la aplicación: si el usuario cierra el resumen
 * (y el ViewModel muere) mientras se escribe o llega la altimetría, el viaje se guarda igual.
 *
 * Primero guarda el viaje tal cual; si [archive] pide altimetría, la pide a Valhalla con la traza real y, si llega,
 * vuelve a guardar el mismo viaje (mismo id) con ella. Un fallo al guardar o al pedir la altimetría no afecta a la
 * pantalla (§14): se pierde solo esa parte.
 */
@Singleton
class TripArchiver @Inject constructor(
    private val history: TripHistoryRepository,
    private val routing: RoutingRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Devuelve la altimetría de [track] cuando llega (null si no se pidió o falló), para la hoja del resumen. */
    fun archive(trip: SavedTrip, track: List<LatLng>, withElevation: Boolean): Deferred<ElevationProfile?> = scope.async {
        safely { history.save(trip) }
        if (!withElevation || track.size < 2) return@async null
        val profile = try {
            routing.elevationFor(track).getOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return@async null
        // Sobre lo que haya ahora en el historial, no sobre la copia de partida: si mientras llegaba la altimetría el
        // usuario le puso nombre (G.6) no se pierde, y si lo borró no se resucita.
        safely { history.get(trip.id)?.let { current -> history.save(current.copy(elevation = profile)) } }
        profile
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sin historial en este viaje (disco lleno, permisos…): la navegación y el resumen siguen.
        }
    }
}
