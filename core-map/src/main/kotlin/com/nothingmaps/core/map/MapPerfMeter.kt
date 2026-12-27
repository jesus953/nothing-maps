package com.nothingmaps.core.map

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Medidor de fluidez del mapa para las versiones de prueba (sin adb no hay otra forma de saber cómo va en el
 * móvil de verdad): fotogramas por segundo del último tramo en que el mapa se movió y lo que tarda cada uno.
 * Solo cuenta mientras el mapa pinta; parado no hace nada.
 */
object MapPerfMeter {
    private val _text = MutableStateFlow<String?>(null)
    val text: StateFlow<String?> = _text

    private var windowStartNs = 0L
    private var lastFrameNs = 0L
    private var frames = 0
    private var busyMs = 0.0
    private var worstGapMs = 0.0

    /** Un fotograma pintado. [frameMs] = lo que tardó el motor en prepararlo y pintarlo. Hilo principal. */
    fun onFrame(nowNs: Long, frameMs: Double) {
        val gapMs = if (lastFrameNs == 0L) 0.0 else (nowNs - lastFrameNs) / 1e6
        // Una pausa larga es que el mapa estaba quieto, no un tirón: empieza un tramo nuevo.
        lastFrameNs = nowNs
        if (gapMs == 0.0 || gapMs > IDLE_GAP_MS) {
            windowStartNs = nowNs
            frames = 1
            busyMs = frameMs
            worstGapMs = 0.0
            return
        }
        if (gapMs > worstGapMs) worstGapMs = gapMs
        frames++
        busyMs += frameMs
        val elapsedMs = (nowNs - windowStartNs) / 1e6
        if (elapsedMs >= WINDOW_MS && frames > 1) {
            _text.value = summary(frames, elapsedMs, busyMs, worstGapMs)
            // Este fotograma abre el tramo siguiente.
            windowStartNs = nowNs
            frames = 1
            busyMs = frameMs
            worstGapMs = 0.0
        }
    }

    /** «58 fps · 6 ms · peor 21 ms». */
    internal fun summary(frames: Int, elapsedMs: Double, busyMs: Double, worstGapMs: Double): String {
        // Entre `frames` fotogramas hay `frames − 1` huecos.
        val fps = Math.round((frames - 1) * 1000.0 / elapsedMs)
        val each = Math.round(busyMs / frames)
        return "$fps fps · $each ms · peor ${Math.round(worstGapMs)} ms"
    }

    internal fun resetForTest() {
        _text.value = null
        windowStartNs = 0L; lastFrameNs = 0L; frames = 0; busyMs = 0.0; worstGapMs = 0.0
    }

    private const val WINDOW_MS = 1_000.0
    private const val IDLE_GAP_MS = 700.0
}
