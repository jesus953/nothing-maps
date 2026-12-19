package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/** Metros a partir de los cuales cerrar a mano enseña el resumen (menos es "empecé y me arrepentí"). */
const val TRIP_SUMMARY_MIN_DISTANCE_M = 200.0

/** Columnas del `DotBar` del resumen (brief §7.6: 47 × 7). */
const val TRIP_PROFILE_COLUMNS = 47

/** Id de la traza en el mapa del resumen (fuente `routes`). */
const val TRIP_TRACE_ROUTE_ID = "trip-trace"

/** Lado mínimo (m) del encuadre de la traza: una traza casi puntual no debe acabar a zoom máximo. */
const val TRIP_TRACE_MIN_SPAN_M = 150.0

/**
 * Hoja de fin de ruta: [stats] son los 4 pares valor/etiqueta (km, tiempo en movimiento, media y máxima) ya
 * formateados; [elevation] solo en bici y a pie, y solo cuando ha llegado la altimetría (si falla, nunca aparece).
 * [trace]: la traza completa recorrida (los tres modos) para el zoom out del resumen.
 */
data class TripEndUi(
    val arrived: Boolean,
    val stats: List<Pair<String, String>>,
    val elevation: TripElevationUi? = null,
    val trace: TripTraceUi? = null,
)

/**
 * Traza recorrida en el mapa del resumen: [route] con la codificación §5 del modo (coche: línea roja; bici: guiones amarillos; a pie:
 * puntos rojos) y sin tramo «recorrido» gris; [start] (disco del marcador de ubicación) y [end] (pin rojo, §7.3);
 * [bounds] = encuadre de toda la traza para el zoom out.
 */
data class TripTraceUi(
    val route: RouteDisplay,
    val start: LatLng,
    val end: LatLng,
    val bounds: BoundingBox,
)

/**
 * La traza completa (sin simplificar) en cualquier modo (el coche con su línea roja continua, §5); null sin 2 puntos.
 * La altimetría sí se queda solo en bici y a pie.
 */
fun tripTraceUi(mode: TravelMode, track: List<LatLng>): TripTraceUi? {
    if (track.size < 2) return null
    return TripTraceUi(
        route = RouteDisplay(id = TRIP_TRACE_ROUTE_ID, mode = mode, geometry = track, role = RouteRole.PRINCIPAL),
        start = track.first(),
        end = track.last(),
        bounds = traceBounds(track, TRIP_TRACE_MIN_SPAN_M),
    )
}

/** Caja que contiene todos los [points], ensanchada alrededor de su centro hasta al menos [minSpanM] por lado. */
fun traceBounds(points: List<LatLng>, minSpanM: Double): BoundingBox {
    require(points.isNotEmpty()) { "Traza vacía" }
    var south = points.minOf { it.lat }
    var north = points.maxOf { it.lat }
    var west = points.minOf { it.lon }
    var east = points.maxOf { it.lon }
    val minLat = minSpanM / METERS_PER_DEG_LAT
    val minLon = minSpanM / (METERS_PER_DEG_LAT * max(cos(Math.toRadians((south + north) / 2)), 0.01))
    if (north - south < minLat) {
        val mid = (south + north) / 2
        south = mid - minLat / 2
        north = mid + minLat / 2
    }
    if (east - west < minLon) {
        val mid = (west + east) / 2
        west = mid - minLon / 2
        east = mid + minLon / 2
    }
    return BoundingBox(south = south, west = west, north = north, east = east)
}

private const val METERS_PER_DEG_LAT = 111_195.0

data class TripElevationUi(
    val heights: List<Float>,
    val minLabel: String,
    val maxLabel: String,
    val gainLabel: String,
    val lossLabel: String,
    val maxGradeLabel: String,
)

/** Los 4 datos del resumen, sin mayúsculas (la UI las aplica a las etiquetas `section`). */
fun TripSummary.toStats(format: FormatUseCase): List<Pair<String, String>> {
    val (distanceValue, distanceUnit) = format.distanceParts(distanceM)
    val minutes = (movingTimeS / 60.0).roundToInt()
    val time = if (minutes < 60) {
        minutes.toString() to "min"
    } else {
        "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}" to "h"
    }
    return listOf(
        distanceValue to distanceUnit,
        time,
        format.speed(avgSpeedKmh) to "km/h media",
        format.speed(maxSpeedKmh) to "km/h máx.",
    )
}

fun ElevationProfile.toTripElevationUi(format: FormatUseCase): TripElevationUi? {
    if (samples.size < 2) return null
    return TripElevationUi(
        heights = resampleHeights(samples.map { it.elevationM.toFloat() }, TRIP_PROFILE_COLUMNS),
        minLabel = minM.roundToInt().toString(),
        maxLabel = maxM.roundToInt().toString(),
        gainLabel = format.elevationDelta(ascentM),
        lossLabel = format.elevationDelta(-descentM),
        maxGradeLabel = format.grade(maxGradePct),
    )
}

/**
 * Reduce (media por tramo) o estira (repitiendo) las alturas a [columns] columnas para el `DotBar`: la altimetría de
 * Valhalla viene cada 20 m, así que un recorrido de 10 km trae ~500 muestras.
 */
fun resampleHeights(heights: List<Float>, columns: Int): List<Float> {
    if (heights.isEmpty() || columns <= 0) return emptyList()
    val n = heights.size
    return List(columns) { col ->
        val from = (col * n / columns).coerceAtMost(n - 1)
        val to = maxOf(from + 1, (col + 1) * n / columns).coerceAtMost(n)
        heights.subList(from, to).average().toFloat()
    }
}
