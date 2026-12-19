package com.nothingmaps.core.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Conducción simulada en depuración (D-13/D-38, docs/plan-auto.md §2.1): sigue la ruta activa de
 * `NavigationEngine.state` con `TraceSimulator`, para probar la navegación (móvil o DHU) sin moverse. En release la
 * implementación es [NoopLocationSimulation] y la ubicación es siempre la real.
 */
interface LocationSimulation {
    val enabled: StateFlow<Boolean>
    fun enable()
    fun disable()

    /**
     * Aparta la posición simulada [meters] a la derecha de la ruta durante [seconds] para provocar el desvío y el
     * recálculo (pulsación larga de depuración en el móvil; el coche puede usarlo igual, sin cast). Se corta antes si
     * llega la ruta recalculada. Devuelve `false` (y no hace nada) si la simulación está apagada o en release.
     */
    fun injectDeviation(meters: Double = DEFAULT_DEVIATION_M, seconds: Double = DEFAULT_DEVIATION_S): Boolean

    companion object {
        /** Más que cualquier umbral de desvío de D-12 (coche 40 m). */
        const val DEFAULT_DEVIATION_M = 60.0
        /** Más que los 5 fixes consecutivos de D-12 a 1 Hz. */
        const val DEFAULT_DEVIATION_S = 12.0
    }
}

/** Release: no hay simulación; [enable] e [injectDeviation] no hacen nada. */
object NoopLocationSimulation : LocationSimulation {
    private val off = MutableStateFlow(false)
    override val enabled: StateFlow<Boolean> = off.asStateFlow()
    override fun enable() = Unit
    override fun disable() = Unit
    override fun injectDeviation(meters: Double, seconds: Double): Boolean = false
}
