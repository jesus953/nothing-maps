package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Nombre legible de un punto del mapa (cambio del cliente 2026-09-27, G.16), con [GeocoderRepository.reverse].
 * Orden de preferencia:
 * 1. POI o lugar con nombre a ≤ [POI_RADIUS_M] del punto pedido («Fuente de la Plaza Mayor»).
 * 2. Dirección (calle + número, o «calle, s/n» si no hay número — [Place.address]).
 * 3. Nombre de la propia calle si el punto cae sobre una vía sin número asociado.
 * 4. Localidad («Madrid»).
 * 5. Coordenadas formateadas ([CoordsFormat]), último recurso: sin red, sin resultado o sin ninguno de los
 *    campos anteriores.
 *
 * Se usa en: pulsación larga, nombre por defecto del marcador, destino del planificador, historial de viajes e
 * inicio/fin de «Punto marcado» (§2 del cambio del cliente). Cachea por celda de ~20 m (D-25: no repetir la
 * misma petición de red al abrir la misma hoja dos veces) — solo se cachean resultados de red que sí llegaron;
 * un fallo (sin conexión, tiempo agotado, 5xx) no se cachea, para reintentar en la siguiente llamada.
 */
class ResolvePlaceNameUseCase @Inject constructor(
    private val geocoder: GeocoderRepository,
) {
    private val mutex = Mutex()
    private val cache = object : LinkedHashMap<String, String>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > CACHE_CAPACITY
    }

    suspend operator fun invoke(point: LatLng): String {
        val key = cellKey(point)
        cachedValue(key)?.let { return it }

        val result = geocoder.reverse(point)
        val name = result.getOrNull()?.let { place -> nameFor(place, point) }
        // result.isFailure (sin red, tiempo agotado, caida del servidor): no se cachea, se reintenta la proxima vez.
        if (result.isSuccess) {
            val resolved = name ?: CoordsFormat.format(point)
            cachePut(key, resolved)
            return resolved
        }
        return CoordsFormat.format(point)
    }

    private fun nameFor(place: Place, query: LatLng): String {
        val address = place.address
        val locality = place.locality
        return when {
            place.kind == PlaceKind.POI && haversineM(place.position, query) <= POI_RADIUS_M -> place.name
            address != null -> address
            place.kind == PlaceKind.CALLE -> place.name
            place.kind == PlaceKind.LOCALIDAD || place.kind == PlaceKind.BARRIO -> place.name
            locality != null -> locality
            else -> CoordsFormat.format(query)
        }
    }

    private suspend fun cachedValue(key: String): String? = mutex.withLock { cache[key] }
    private suspend fun cachePut(key: String, value: String) = mutex.withLock { cache[key] = value }

    /** Celda de ~20 m de lado (grados fijos: a 37-40° N, 0,0002° son ~17-22 m en ambos ejes;
     *  no hace falta mas precision para una cache que solo evita pedir dos veces el mismo sitio). */
    private fun cellKey(p: LatLng): String {
        val latCell = Math.round(p.lat / CELL_DEG)
        val lonCell = Math.round(p.lon / CELL_DEG)
        return "$latCell:$lonCell"
    }

    private fun haversineM(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h.coerceAtMost(1.0)))
    }

    private companion object {
        const val POI_RADIUS_M = 40.0
        const val CELL_DEG = 0.0002
        const val CACHE_CAPACITY = 200
        const val EARTH_RADIUS_M = 6_371_000.0
    }
}

/** «37,15240, −1,89450» (5 decimales, coma del locale es, signo − en los negativos): coordenadas legibles cuando
 *  no hay nada mejor (§2 del cambio del cliente 2026-09-27). También sirve para pintar la hoja al instante,
 *  antes de que [ResolvePlaceNameUseCase] termine de resolver el nombre por red. */
object CoordsFormat {
    fun format(p: LatLng): String = "${digits(p.lat)}, ${digits(p.lon)}"

    private fun digits(value: Double): String {
        val raw = String.format(Locale.ROOT, "%.5f", abs(value))
        // Coma decimal en español y portugués; punto en inglés.
        val magnitude = if (Lang.current == Lang.EN) raw else raw.replace('.', ',')
        return if (value < 0) "−$magnitude" else magnitude
    }
}
