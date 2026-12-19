package com.nothingmaps.glyph

/**
 * Lenguaje de luces (brief §11.3): NavigationState → NavGlyphFrame.
 *
 *  - lejos de la maniobra ............ E1 respirando (IDLE)
 *  - dentro de la distancia de aviso  barra de progreso en C1 (se llena al acercarse)
 *  - a "turnOn" metros ............... se encienden las zonas de dirección (fijas) + barra
 *  - a "blink" metros ................ parpadeo de la dirección + cuenta atrás en D1 (se vacía)
 *  - rotonda ......................... anillo girando en el sentido de circulación
 *  - desvío / recalculando ........... D1 en vaivén
 *  - llegada ......................... anillo completo + E1 tres pulsos → apagar
 *
 * Umbrales por modo, en metros. Puro y sin dependencias del SDK: se testea con JUnit.
 */
class GlyphNavigationMapper(private val mirror: Boolean = false) {

    private data class Thresholds(val warn: Double, val turnOn: Double, val blink: Double, val countdown: Double)

    private fun thresholds(mode: TravelMode) = when (mode) {
        TravelMode.COCHE -> Thresholds(warn = 400.0, turnOn = 150.0, blink = 50.0, countdown = 100.0)
        TravelMode.BICI -> Thresholds(warn = 200.0, turnOn = 80.0, blink = 25.0, countdown = 50.0)
        TravelMode.PIE -> Thresholds(warn = 120.0, turnOn = 40.0, blink = 15.0, countdown = 30.0)
    }

    private fun direction(kind: ManeuverKind): Set<Int> {
        val base = when (kind) {
            ManeuverKind.DERECHA -> Phone2.RIGHT
            ManeuverKind.IZQUIERDA -> Phone2.LEFT
            ManeuverKind.LEVE_DERECHA -> Phone2.SLIGHT_RIGHT
            ManeuverKind.LEVE_IZQUIERDA -> Phone2.SLIGHT_LEFT
            ManeuverKind.CAMBIO_SENTIDO -> Phone2.UTURN
            else -> emptySet()
        }
        if (!mirror) return base
        return base.map { mirrorChannel(it) }.toSet()
    }

    /** Espejo izquierda↔derecha para cuando el usuario mira la trasera "al revés" (configurable en Ajustes). */
    private fun mirrorChannel(c: Int): Int = when (c) {
        Phone2.A1 -> Phone2.B1; Phone2.B1 -> Phone2.A1
        Phone2.A2 -> Phone2.C6; Phone2.C6 -> Phone2.A2
        Phone2.C2 -> Phone2.C5; Phone2.C5 -> Phone2.C2
        Phone2.C3 -> Phone2.C6; else -> c
    }

    fun map(s: GlyphNavInput): NavGlyphFrame {
        if (s.arrived || s.maneuver == ManeuverKind.LLEGADA && s.distanceToManeuverM < 15) return NavGlyphFrame.ARRIVED
        if (s.recalculating || s.offRoute) return NavGlyphFrame.RECALCULATING

        val t = thresholds(s.mode)
        val d = s.distanceToManeuverM
        if (d > t.warn) return NavGlyphFrame.IDLE

        val progress = (100.0 * (1.0 - d / t.warn)).toInt().coerceIn(0, 100)

        if (s.maneuver == ManeuverKind.ROTONDA && d <= t.turnOn) {
            val ring = if (s.roundaboutClockwise) Phone2.RING_CW else Phone2.RING_CCW
            return NavGlyphFrame(progress = progress, progressZone = NavGlyphFrame.ProgressZone.C1, spin = ring)
        }

        val dir = if (d <= t.turnOn) direction(s.maneuver) else emptySet()
        val blink = d <= t.blink && dir.isNotEmpty()

        // Fase final: cuenta atrás en D1 (se vacía de arriba abajo) manteniendo la dirección.
        if (d <= t.countdown && dir.isNotEmpty()) {
            val left = (100.0 * d / t.countdown).toInt().coerceIn(0, 100)
            return NavGlyphFrame(
                channels = dir, progress = left, progressZone = NavGlyphFrame.ProgressZone.D1, reverse = true,
                anim = if (blink) NavGlyphFrame.Anim(periodMs = 500, cycles = 1000, intervalMs = 100) else null,
            )
        }
        return NavGlyphFrame(channels = dir, progress = progress, progressZone = NavGlyphFrame.ProgressZone.C1)
    }
}
