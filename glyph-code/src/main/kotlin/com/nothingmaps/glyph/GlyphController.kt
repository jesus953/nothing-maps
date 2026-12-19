package com.nothingmaps.glyph

/** Abstracción del hardware. La app solo habla con esta interfaz. */
interface GlyphController {
    /** true si el dispositivo tiene Glyph y el servicio está disponible (para mostrar u ocultar el botón). */
    val isAvailable: Boolean
    /** Enlaza el servicio y abre sesión. Idempotente. Solo con la app en PRIMER PLANO (requisito del SDK). */
    fun start()
    /** Pinta un frame. Llamar como máximo ~2 veces/segundo; la sesión ya lo limita. */
    fun render(frame: NavGlyphFrame)
    /** Apaga las luces, cierra sesión y libera el servicio. */
    fun stop()
}

object NoopGlyphController : GlyphController {
    override val isAvailable = false
    override fun start() {}
    override fun render(frame: NavGlyphFrame) {}
    override fun stop() {}
}
