package com.nothingmaps.map.data

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tan

/** Tesela XYZ (esquema «slippy map»): [z] nivel, [x] columna desde el oeste, [y] fila desde el norte. */
data class TileId(val z: Int, val x: Int, val y: Int) {
    /** Tesela que la contiene [levels] niveles más arriba; null si se sale por encima de z0. */
    fun ancestor(levels: Int): TileId? = if (levels > z) null else TileId(z - levels, x shr levels, y shr levels)
}

/**
 * Mercator web normalizado: el mundo es el cuadrado [0,1]×[0,1], (0,0) arriba a la izquierda (180°O, ~85°N).
 * Siempre en Double: a z14 un Float no distingue ni un metro.
 */
object Mercator {
    const val EARTH_CIRCUMFERENCE_M = 40_075_016.686

    fun xOfLon(lon: Double): Double = (lon + 180.0) / 360.0

    fun yOfLat(lat: Double): Double {
        val r = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
        return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0
    }

    fun lonOfX(x: Double): Double = x * 360.0 - 180.0

    fun latOfY(y: Double): Double = Math.toDegrees(atan(0.5 * (exp(PI * (1 - 2 * y)) - exp(-PI * (1 - 2 * y)))))

    /** Metros reales (sobre el terreno) que mide una unidad de mercator normalizado a la latitud de [y]. */
    fun metersPerUnit(y: Double): Double = EARTH_CIRCUMFERENCE_M * cos(Math.toRadians(latOfY(y)))
}
