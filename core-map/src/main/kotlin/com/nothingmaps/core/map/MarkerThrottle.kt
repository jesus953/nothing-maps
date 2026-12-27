package com.nothingmaps.core.map

import com.nothingmaps.core.model.LatLng
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** Menos de esto no se nota en pantalla: no merece reescribir la fuente `markers` (ver `NothingMapState.drawMarkers`). */
internal const val LEAD_MIN_MOVE_PX = 0.3
internal const val LEAD_MIN_TURN_DEG = 1.5f

/**
 * ¿Se nota en pantalla el paso de [drawn] (lo último escrito en la fuente) a [next]? Se compara siempre con lo
 * dibujado, no con el fotograma anterior, así que los cambios pequeños se acumulan y acaban redibujándose: el error
 * máximo que queda en pantalla es de [LEAD_MIN_MOVE_PX] píxeles y [LEAD_MIN_TURN_DEG] grados.
 */
internal fun leadVisiblyChanged(drawn: MapMarkers?, next: MapMarkers, metersPerPixel: Double): Boolean {
    if (drawn == null || metersPerPixel <= 0.0) return true
    val a = drawn.puck
    val b = next.puck
    if ((a == null) != (b == null)) return true
    if (a != null && b != null) {
        // Precisión, velocidad… cambian el dibujo (halo) o la extrapolación: cualquier diferencia cuenta.
        if (a.copy(position = b.position, headingDeg = b.headingDeg) != b) return true
        if (movedPx(a.position, b.position, metersPerPixel) >= LEAD_MIN_MOVE_PX) return true
        if (turned(a.headingDeg, b.headingDeg)) return true
    }
    val c = drawn.navArrow
    val d = next.navArrow
    if ((c == null) != (d == null)) return true
    if (c != null && d != null) {
        if (c.copy(position = d.position, bearingDeg = d.bearingDeg) != d) return true
        if (movedPx(c.position, d.position, metersPerPixel) >= LEAD_MIN_MOVE_PX) return true
        if (turned(c.bearingDeg, d.bearingDeg)) return true
    }
    // El resto de MapMarkers (destino, pines…) no viaja en `lead`: lo marca `markersDirty`.
    return drawn.copy(puck = next.puck, navArrow = next.navArrow) != next
}

private fun movedPx(a: LatLng, b: LatLng, metersPerPixel: Double): Double {
    val dy = (b.lat - a.lat) * 111_320.0
    val dx = (b.lon - a.lon) * 111_320.0 * cos(Math.toRadians(a.lat))
    return hypot(dx, dy) / metersPerPixel
}

private fun turned(a: Float?, b: Float?): Boolean {
    if (a == null || b == null) return a != b
    val diff = abs(((b - a + 540f) % 360f) - 180f)
    return diff >= LEAD_MIN_TURN_DEG
}
