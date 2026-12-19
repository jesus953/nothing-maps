package com.nothingmaps.glyph

import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphException
import com.nothing.ketchum.GlyphFrame
import com.nothing.ketchum.GlyphManager

/**
 * Implementación real sobre el Glyph Developer Kit (paquete com.nothing.ketchum).
 * Ciclo: init(callback) → onServiceConnected: register(DEVICE_22111) + openSession() → toggle/animate/displayProgress… → closeSession() + unInit().
 * Solo Phone (2) (Common.is22111()); el resto de modelos Nothing se pueden añadir con sus propias tablas de zonas.
 */
class NothingGlyphController(private val context: Context) : GlyphController {

    private var manager: GlyphManager? = null
    private var sessionOpen = false
    private var pending: NavGlyphFrame? = null
    private var last: NavGlyphFrame? = null

    override val isAvailable: Boolean get() = Common.is22111()

    private val callback = object : GlyphManager.Callback {
        override fun onServiceConnected(name: ComponentName?) {
            val gm = manager ?: return
            try {
                if (Common.is22111()) gm.register(Glyph.DEVICE_22111)
                gm.openSession()
                sessionOpen = true
                pending?.let { render(it) }
            } catch (e: GlyphException) {
                Log.e(TAG, "openSession: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            sessionOpen = false
            runCatching { manager?.closeSession() }
        }
    }

    override fun start() {
        if (!isAvailable || manager != null) return
        manager = GlyphManager.getInstance(context.applicationContext).also { it.init(callback) }
    }

    override fun render(frame: NavGlyphFrame) {
        val gm = manager ?: return
        if (!sessionOpen) { pending = frame; return }
        if (frame == last) return
        last = frame
        try {
            if (frame == NavGlyphFrame.OFF) { gm.turnOff(); return }
            val b: GlyphFrame.Builder = gm.glyphFrameBuilder
            frame.channels.forEach { b.buildChannel(it) }
            frame.anim?.let { b.buildPeriod(it.periodMs).buildCycles(it.cycles).buildInterval(it.intervalMs) }
            when {
                frame.progress != null -> {
                    // La barra vive en C1 o D1: se añaden explícitamente sus segmentos al frame.
                    val zone = if (frame.progressZone == NavGlyphFrame.ProgressZone.C1) Phone2.C1 else Phone2.D1
                    zone.forEach { b.buildChannel(it) }
                    if (frame.channels.isEmpty()) gm.displayProgress(b.build(), frame.progress, frame.reverse)
                    else gm.displayProgressAndToggle(b.build(), frame.progress, frame.reverse) // dirección fija + barra
                }
                frame.anim != null -> gm.animate(b.build())
                else -> gm.toggle(b.build())
            }
        } catch (e: GlyphException) {
            Log.e(TAG, "render: ${e.message}")
        }
    }

    override fun stop() {
        val gm = manager ?: return
        runCatching { gm.turnOff() }
        runCatching { gm.closeSession() }
        runCatching { gm.unInit() }
        manager = null; sessionOpen = false; last = null; pending = null
    }

    private companion object { const val TAG = "NothingGlyph" }
}

object GlyphControllerFactory {
    fun create(context: Context): GlyphController =
        if (Common.is22111()) NothingGlyphController(context) else NoopGlyphController
}
