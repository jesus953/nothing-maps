package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.domain.DefaultModeUseCase
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Minutos a un lugar guardado, ya con el modo elegido (brief §9.1, §9.8, F8a G.8). */
data class PlaceTime(val mode: TravelMode, val durationS: Double)

/**
 * Tiempos de viaje a cada [SavedPlace] desde [LatLng] de origen, para las etiquetas «7 MIN» de Guardados y los
 * accesos rápidos (§9.1, G.14). Modo = `preferredMode` del lugar o, si no hay preferencia, [DefaultModeUseCase]
 * según la distancia recta (a pie si < 2 km, si no coche). Máx. 2 peticiones a Valhalla a la vez (D-25); caché de
 * 5 minutos por (placeId, modo, origen redondeado a 100 m); si un lugar no tiene ruta, no aparece en el mapa
 * resultado (la etiqueta se oculta en la UI, §14) en vez de romper el resto.
 */
class TravelTimesUseCase @Inject constructor(
    private val routing: RoutingRepository,
) {
    private var clock: () -> Long = System::currentTimeMillis

    /** Solo para tests: la inyección de Hilt usa siempre el constructor de arriba con el reloj real. */
    constructor(routing: RoutingRepository, clock: () -> Long) : this(routing) {
        this.clock = clock
    }

    private val defaultMode = DefaultModeUseCase()
    private val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)
    private val cacheMutex = Mutex()
    private val cache = mutableMapOf<CacheKey, CacheEntry>()

    fun times(origin: LatLng, places: List<SavedPlace>): Flow<Map<String, PlaceTime>> = channelFlow {
        val resultMutex = Mutex()
        val state = mutableMapOf<String, PlaceTime>()
        val originCell = originCell(origin)
        send(state.toMap())

        coroutineScope {
            places.forEach { saved ->
                launch {
                    val time = resolve(origin, originCell, saved)
                    if (time != null) {
                        resultMutex.withLock {
                            state[saved.place.id] = time
                            send(state.toMap())
                        }
                    }
                }
            }
        }
    }

    private suspend fun resolve(origin: LatLng, originCell: String, saved: SavedPlace): PlaceTime? {
        val distanceM = haversineM(origin, saved.place.position)
        val mode = saved.preferredMode ?: defaultMode(distanceM)
        val key = CacheKey(saved.place.id, mode, originCell)

        cacheMutex.withLock { cache[key] }?.let { entry ->
            if (clock() - entry.atMs < CACHE_TTL_MS) return entry.time
        }

        val request = RouteRequest(
            origin = Waypoint(origin, ORIGIN_NAME, isCurrentLocation = true),
            destination = Waypoint(saved.place.position, saved.place.name, placeId = saved.place.id),
            mode = mode,
        )
        val route = semaphore.withPermit { routing.routes(request) }.getOrNull()?.firstOrNull() ?: return null
        val time = PlaceTime(mode, route.durationS)
        cacheMutex.withLock { cache[key] = CacheEntry(time, clock()) }
        return time
    }

    /** Celda de ~100 m (D-25): id de rejilla en metros, no en decimales, así funciona a cualquier latitud. */
    private fun originCell(origin: LatLng): String {
        val metersPerDegLat = 111_320.0
        val metersPerDegLon = 111_320.0 * cos(Math.toRadians(origin.lat))
        val latIdx = (origin.lat * metersPerDegLat / CACHE_CELL_M).roundToLong()
        val lonIdx = (origin.lon * metersPerDegLon / CACHE_CELL_M).roundToLong()
        return "$latIdx:$lonIdx"
    }

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val r = 6_371_000.0
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(lat1) * kotlin.math.cos(lat2) * kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(h))
    }

    private data class CacheKey(val placeId: String, val mode: TravelMode, val originCell: String)
    private data class CacheEntry(val time: PlaceTime, val atMs: Long)

    private companion object {
        const val MAX_CONCURRENT_REQUESTS = 2   // D-25
        const val CACHE_TTL_MS = 5 * 60 * 1_000L
        const val CACHE_CELL_M = 100.0
        val ORIGIN_NAME: String get() = tr("Mi ubicación", "Your location", "Sua localização", ptPt = "A tua localização")
    }
}
