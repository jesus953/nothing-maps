package com.nothingmaps.feature.auto.mirror

/**
 * ¿El coche está parado? Decide con la velocidad GPS del móvil, con histéresis para que un semáforo o el ruido del GPS
 * no hagan parpadear el espejo:
 * - en marcha en cuanto pasa de [MOVING_MPS] (5 km/h);
 * - parado otra vez cuando lleva [PARKED_HOLD_MS] por debajo de [PARKED_MPS] (2 km/h).
 * Un fix sin velocidad no cambia nada. Sin GPS (garaje) se queda como estaba; al empezar, parado.
 */
class ParkedGate {
    var parked: Boolean = true
        private set
    private var slowSinceMs: Long? = null

    /** Devuelve true si ha cambiado el estado. */
    fun onFix(speedMps: Float?, timeMs: Long): Boolean {
        speedMps ?: return false
        val before = parked
        if (speedMps > MOVING_MPS) {
            parked = false
            slowSinceMs = null
        } else if (!parked) {
            if (speedMps < PARKED_MPS) {
                val since = slowSinceMs ?: timeMs.also { slowSinceMs = it }
                if (timeMs - since >= PARKED_HOLD_MS) parked = true
            } else {
                slowSinceMs = null
            }
        }
        return parked != before
    }

    companion object {
        const val MOVING_MPS = 5f / 3.6f
        const val PARKED_MPS = 2f / 3.6f
        const val PARKED_HOLD_MS = 3_000L
    }
}
