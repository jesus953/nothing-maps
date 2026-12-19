package com.nothingmaps.feature.auto.mirror

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Servicio de accesibilidad «Toques del coche» (T8.11): reproduce en el móvil los toques y arrastres hechos en la
 * pantalla del coche mientras se ve el espejo. No lee nada de la pantalla (no escucha eventos); solo hace gestos.
 * El usuario lo activa una vez en Ajustes → Accesibilidad (instalada a mano: antes, «Permitir ajustes restringidos»).
 */
class MirrorTouchService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        Log.i(TAG, "toques del coche activos")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    private fun gesture(path: Path, durationMs: Long) {
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    companion object {
        private const val TAG = "Espejo"

        @Volatile
        private var instance: MirrorTouchService? = null

        val enabled: Boolean get() = instance != null

        /** Toque en ([x], [y]) px de la pantalla del móvil. */
        fun tap(x: Float, y: Float): Boolean {
            val service = instance ?: return false
            service.gesture(Path().apply { moveTo(x, y) }, TAP_MS)
            return true
        }

        /** Arrastre de ([x1], [y1]) a ([x2], [y2]) en [durationMs]. */
        fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
            val service = instance ?: return false
            service.gesture(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, durationMs)
            return true
        }

        private const val TAP_MS = 60L
    }
}
