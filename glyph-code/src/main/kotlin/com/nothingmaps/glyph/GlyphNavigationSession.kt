package com.nothingmaps.glyph

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Une NavigationEngine, el botón "Glyph" de la UI y el hardware.
 *   - enabled = botón de la barra de navegación (por modo, recordado en GlyphPreferences)
 *   - limita a 2 Hz y solo envía frames distintos
 *   - gestiona la animación de rotonda (spin) y el apagado al desactivar o al terminar
 * Debe vivir en la Activity/ViewModel de navegación (primer plano). Al salir: stop().
 */
class GlyphNavigationSession(
    private val controller: GlyphController,
    private val scope: CoroutineScope,
    private val mapper: GlyphNavigationMapper = GlyphNavigationMapper(),
) {
    private var job: Job? = null
    private var spinJob: Job? = null

    val available: Boolean get() = controller.isAvailable

    fun bind(input: Flow<GlyphNavInput>, enabled: Flow<Boolean>) {
        stop()
        job = combine(input.sample(500), enabled.distinctUntilChanged()) { s, on -> on to (if (on) mapper.map(s) else NavGlyphFrame.OFF) }
            .distinctUntilChanged()
            .onEach { (on, frame) ->
                if (on) controller.start()
                spinJob?.cancel()
                if (frame.spin != null) spinJob = scope.launch { spin(frame) }
                else controller.render(frame)
                if (!on) controller.stop()
            }
            .launchIn(scope)
    }

    /** Rotonda: el anillo "gira" encendiendo un segmento tras otro; la barra de progreso se mantiene. */
    private suspend fun spin(frame: NavGlyphFrame) {
        val seq = frame.spin ?: return
        var i = 0
        while (true) {
            controller.render(frame.copy(spin = null, channels = frame.channels + seq[i % seq.size]))
            i++
            delay(frame.spinStepMs)
        }
    }

    fun stop() {
        spinJob?.cancel(); job?.cancel()
        controller.render(NavGlyphFrame.OFF)
        controller.stop()
    }
}
