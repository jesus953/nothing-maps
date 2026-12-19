package com.nothingmaps.core.domain

import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.LatLng
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Proyeccion de un punto sobre una [RouteGeometry]: distancia recorrida, distancia perpendicular y punto mas cercano. */
data class Projection(val alongM: Double, val offsetM: Double, val segmentIndex: Int, val point: LatLng)

/**
 * Geometria de una ruta (polyline decodificada) con utilidades para el motor de navegacion:
 * proyectar la posicion del usuario, cortar en recorrido/restante, interpolar punto y rumbo.
 */
class RouteGeometry(private val points: List<LatLng>) {

    /** Distancia acumulada (m) hasta cada punto; cumulative[0] == 0. */
    private val cumulative: DoubleArray = DoubleArray(points.size).also { arr ->
        for (i in 1 until points.size) {
            arr[i] = arr[i - 1] + haversineM(points[i - 1], points[i])
        }
    }

    val lengthM: Double = if (points.isEmpty()) 0.0 else cumulative.last()

    /**
     * Proyecta [p] sobre la geometria. Busca primero en una ventana de [windowM] metros alrededor del segmento
     * `fromIndexHint` (evita saltar a un tramo de vuelta en calles de ida y vuelta); si no hay tramos dentro de la
     * ventana, recorre toda la geometria.
     */
    fun project(p: LatLng, fromIndexHint: Int = 0, windowM: Double = 200.0): Projection {
        require(points.size >= 2) { "La geometria necesita al menos 2 puntos" }
        val hintIndex = fromIndexHint.coerceIn(0, points.size - 2)
        val hintAlong = cumulative[hintIndex]
        val windowed = (0 until points.size - 1).filter { i ->
            val segStart = cumulative[i]
            val segEnd = cumulative[i + 1]
            segEnd >= hintAlong - windowM && segStart <= hintAlong + windowM
        }
        val candidates = windowed.ifEmpty { (0 until points.size - 1).toList() }
        val projections = candidates.map { projectOnSegment(p, it) }
        val minOffset = projections.minOf { it.offsetM }
        // Si varios tramos dan (casi) el mismo offset (calles de ida y vuelta), gana el mas cercano al hint:
        // evita que la proyeccion salte al tramo de vuelta aunque este a la misma distancia perpendicular.
        return projections.filter { it.offsetM <= minOffset + TIE_TOLERANCE_M }
            .minByOrNull { kotlin.math.abs(it.alongM - hintAlong) }
            ?: Projection(0.0, haversineM(p, points[0]), 0, points[0])
    }

    private fun projectOnSegment(p: LatLng, segmentIndex: Int): Projection {
        val a = points[segmentIndex]
        val b = points[segmentIndex + 1]
        val (ax, ay) = 0.0 to 0.0
        val (bx, by) = localXY(a, b)
        val (px, py) = localXY(a, p)
        val segLenSq = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
        val dot = (px - ax) * (bx - ax) + (py - ay) * (by - ay)
        val t = if (segLenSq <= 0.0) 0.0 else (dot / segLenSq).coerceIn(0.0, 1.0)
        val projected = LatLng(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon))
        val segLenM = haversineM(a, b)
        val alongM = cumulative[segmentIndex] + t * segLenM
        val offsetM = haversineM(p, projected)
        return Projection(alongM, offsetM, segmentIndex, projected)
    }

    /** Divide la geometria en recorrido (0..atM) y restante (atM..fin). */
    fun split(atM: Double): Pair<List<LatLng>, List<LatLng>> {
        if (points.isEmpty()) return emptyList<LatLng>() to emptyList()
        val clamped = atM.coerceIn(0.0, lengthM)
        val segmentIndex = segmentIndexAt(clamped)
        val cut = pointAt(clamped)
        val traveled = points.subList(0, segmentIndex + 1).toMutableList().also { it.add(cut) }
        val remaining = mutableListOf(cut).also { it.addAll(points.subList(segmentIndex + 1, points.size)) }
        return traveled to remaining
    }

    /** Punto interpolado a la distancia [m] a lo largo de la ruta. */
    fun pointAt(m: Double): LatLng {
        if (points.isEmpty()) throw IllegalStateException("Geometria vacia")
        if (points.size == 1) return points[0]
        val clamped = m.coerceIn(0.0, lengthM)
        val segmentIndex = segmentIndexAt(clamped)
        val a = points[segmentIndex]
        val b = points[segmentIndex + 1]
        val segStart = cumulative[segmentIndex]
        val segLen = cumulative[segmentIndex + 1] - segStart
        val t = if (segLen <= 0.0) 0.0 else ((clamped - segStart) / segLen).coerceIn(0.0, 1.0)
        return LatLng(a.lat + t * (b.lat - a.lat), a.lon + t * (b.lon - a.lon))
    }

    /** Rumbo (0..360) del tramo que contiene la distancia [m]. */
    fun bearingAt(m: Double): Float {
        if (points.size < 2) return 0f
        val clamped = m.coerceIn(0.0, lengthM)
        val segmentIndex = segmentIndexAt(clamped)
        return bearing(points[segmentIndex], points[segmentIndex + 1])
    }

    fun bounds(): BoundingBox {
        if (points.isEmpty()) return BoundingBox(0.0, 0.0, 0.0, 0.0)
        var south = points[0].lat
        var north = points[0].lat
        var west = points[0].lon
        var east = points[0].lon
        for (pt in points) {
            if (pt.lat < south) south = pt.lat
            if (pt.lat > north) north = pt.lat
            if (pt.lon < west) west = pt.lon
            if (pt.lon > east) east = pt.lon
        }
        return BoundingBox(south, west, north, east)
    }

    private fun segmentIndexAt(m: Double): Int {
        for (i in 0 until points.size - 1) {
            if (m <= cumulative[i + 1] || i == points.size - 2) return i
        }
        return 0
    }

    private companion object {
        const val EARTH_RADIUS_M = 6_371_000.0
        const val TIE_TOLERANCE_M = 0.5

        fun haversineM(a: LatLng, b: LatLng): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - min(1.0, h)))
        }

        /** Proyeccion plana local (metros) de [p] con origen en [origin]; valida para distancias cortas. */
        fun localXY(origin: LatLng, p: LatLng): Pair<Double, Double> {
            val latRad = Math.toRadians(origin.lat)
            val x = Math.toRadians(p.lon - origin.lon) * EARTH_RADIUS_M * cos(latRad)
            val y = Math.toRadians(p.lat - origin.lat) * EARTH_RADIUS_M
            return x to y
        }

        fun bearing(a: LatLng, b: LatLng): Float {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val y = sin(dLon) * cos(lat2)
            val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
            val deg = Math.toDegrees(atan2(y, x))
            return ((deg + 360.0) % 360.0).toFloat()
        }
    }
}
