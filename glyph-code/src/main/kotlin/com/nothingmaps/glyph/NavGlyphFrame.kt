package com.nothingmaps.glyph

/** Descripción independiente del SDK de lo que debe mostrar la trasera en un instante. */
data class NavGlyphFrame(
    /** Canales fijos encendidos (índices de Phone2). */
    val channels: Set<Int> = emptySet(),
    /** 0..100 sobre [progressZone]; null = sin barra. */
    val progress: Int? = null,
    val progressZone: ProgressZone = ProgressZone.C1,
    /** Con progress: la barra se vacía en lugar de llenarse. */
    val reverse: Boolean = false,
    /** Respiración/parpadeo de [channels] (usa GlyphManager.animate). */
    val anim: Anim? = null,
    /** Secuencia de canales que se encienden uno tras otro (rotonda). La gestiona GlyphNavigationSession. */
    val spin: List<Int>? = null,
    val spinStepMs: Long = 120,
) {
    enum class ProgressZone { C1, D1 }
    data class Anim(val periodMs: Int, val cycles: Int, val intervalMs: Int)

    companion object {
        val OFF = NavGlyphFrame()
        /** Latido lento en E1 = "navegando, sigue recto". */
        val IDLE = NavGlyphFrame(channels = setOf(Phone2.E1), anim = Anim(periodMs = 3000, cycles = 1000, intervalMs = 0))
        val RECALCULATING = NavGlyphFrame(channels = Phone2.D1.toSet(), anim = Anim(periodMs = 800, cycles = 1000, intervalMs = 0))
        val ARRIVED = NavGlyphFrame(channels = Phone2.ALL_RING + Phone2.E1, anim = Anim(periodMs = 600, cycles = 3, intervalMs = 200))
    }
}

/** Entrada mínima que el módulo necesita de NavigationState (la app la construye con un map{}). */
data class GlyphNavInput(
    val mode: TravelMode,
    val maneuver: ManeuverKind,
    val distanceToManeuverM: Double,
    val offRoute: Boolean = false,
    val recalculating: Boolean = false,
    val arrived: Boolean = false,
    /** Sentido de giro de la rotonda (España: antihorario). */
    val roundaboutClockwise: Boolean = false,
)

enum class TravelMode { COCHE, PIE, BICI }

/** Los 8 tipos de maniobra de la app (mismos que iconos/dot/). */
enum class ManeuverKind { RECTO, DERECHA, IZQUIERDA, LEVE_DERECHA, LEVE_IZQUIERDA, CAMBIO_SENTIDO, ROTONDA, LLEGADA }
