package com.nothingmaps.core.map

import com.nothingmaps.core.model.TravelMode

/**
 * Camara de navegacion guiada por modo (brief "Zoom por defecto", plan §2.8 y la orden de esta tarea):
 * coche z 16.5-17.5 segun velocidad con `pitch 45°` y rumbo arriba; pie 2D fijo a z18 (etiquetas grandes,
 * sin inclinacion); bici a z17 con rumbo arriba. Pura: sin dependencias de Android, testeable en JVM.
 */
object NavCamera {
    private const val COCHE_ZOOM_MIN = 16.5
    private const val COCHE_ZOOM_MAX = 17.5
    private const val COCHE_SPEED_SLOW_KMH = 15.0 // ciudad: zoom mas cercano
    private const val COCHE_SPEED_FAST_KMH = 90.0 // autovia: zoom mas alejado, se ve mas via por delante

    private const val PIE_ZOOM = 18.0
    private const val BICI_ZOOM = 17.0

    private const val COCHE_PITCH = 45.0
    private const val PIE_PITCH = 0.0
    private const val BICI_PITCH = 0.0

    /** Zoom de navegacion para [mode] a la velocidad [speedKmh] (null = detenido/sin dato). */
    fun zoomFor(mode: TravelMode, speedKmh: Int?): Double = when (mode) {
        TravelMode.COCHE -> {
            val speed = (speedKmh?.toDouble() ?: COCHE_SPEED_SLOW_KMH)
                .coerceIn(COCHE_SPEED_SLOW_KMH, COCHE_SPEED_FAST_KMH)
            val t = (speed - COCHE_SPEED_SLOW_KMH) / (COCHE_SPEED_FAST_KMH - COCHE_SPEED_SLOW_KMH)
            COCHE_ZOOM_MAX - t * (COCHE_ZOOM_MAX - COCHE_ZOOM_MIN)
        }
        TravelMode.PIE -> PIE_ZOOM
        TravelMode.BICI -> BICI_ZOOM
    }

    /** Inclinacion de la camara en navegacion: solo el coche se inclina (brief §6). */
    fun pitchFor(mode: TravelMode): Double = when (mode) {
        TravelMode.COCHE -> COCHE_PITCH
        TravelMode.PIE -> PIE_PITCH
        TravelMode.BICI -> BICI_PITCH
    }

    /** [FollowMode.RumboArriba] listo para [NothingMapState.follow] durante la navegacion guiada de [mode]. */
    fun followFor(mode: TravelMode, speedKmh: Int?): FollowMode.RumboArriba =
        FollowMode.RumboArriba(zoom = zoomFor(mode, speedKmh), pitch = pitchFor(mode))
}
