package com.nothingmaps.feature.auto.map

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.car.app.SurfaceCallback
import androidx.core.content.ContextCompat
import com.nothingmaps.core.map.surface.SurfaceMapHost
import kotlin.math.pow

/**
 * Solo en depuración (lo registra [CarMapController] si la app es depurable): gestos sintéticos por
 * `adb shell am broadcast` que entran por el mismo `SurfaceCallback` que los del coche, para probar en el DHU sin
 * pantalla táctil y medir fotogramas durante un arrastre (criterio 6 del spike, `logcat -s NothingMap`):
 *   -a com.nothingmaps.car.PAN   --ef dx -600 --ef dy 0 --ei steps 60 --ei ms 16
 *   -a com.nothingmaps.car.PINCH --ef factor 2 --ef x 400 --ef y 250 --ei steps 20 --ei ms 16
 *   -a com.nothingmaps.car.FLING --ef vx 3000 --ef vy 0
 *   -a com.nothingmaps.car.TAP   --ef x 400 --ef y 250 --ei count 2 --ei ms 150
 */
internal class CarMapDebugGestures(
    private val callback: SurfaceCallback,
    private val host: SurfaceMapHost,
) : BroadcastReceiver() {
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    fun register(context: Context) {
        if (registered) return
        val filter = IntentFilter().apply { ACTIONS.forEach(::addAction) }
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_EXPORTED)
        registered = true
    }

    fun unregister(context: Context) {
        if (!registered) return
        handler.removeCallbacksAndMessages(null)
        runCatching { context.unregisterReceiver(this) }
        registered = false
    }

    override fun onReceive(context: Context, intent: Intent) {
        val steps = intent.getIntExtra("steps", 30).coerceAtLeast(1)
        val ms = intent.getIntExtra("ms", 16).toLong()
        Log.i("NothingCar", "gesto sintético: ${intent.action} steps=$steps ms=$ms")
        when (intent.action) {
            PAN -> {
                // Dedo que se mueve (dx, dy) en total: el host manda la distancia al revés (como GestureDetector).
                val dx = intent.getFloatExtra("dx", -400f) / steps
                val dy = intent.getFloatExtra("dy", 0f) / steps
                host.resetFrameStats()
                repeat(steps) { i -> handler.postDelayed({ callback.onScroll(-dx, -dy) }, i * ms) }
                handler.postDelayed({ host.logFrameStats("arrastre $steps pasos") }, steps * ms + 300)
            }
            PINCH -> {
                val step = intent.getFloatExtra("factor", 2f).toDouble().pow(1.0 / steps).toFloat()
                val x = intent.getFloatExtra("x", -1f)
                val y = intent.getFloatExtra("y", -1f)
                repeat(steps) { i -> handler.postDelayed({ callback.onScale(x, y, step) }, i * ms) }
            }
            FLING -> callback.onFling(intent.getFloatExtra("vx", 3000f), intent.getFloatExtra("vy", 0f))
            TAP -> {
                val x = intent.getFloatExtra("x", 400f)
                val y = intent.getFloatExtra("y", 250f)
                val gap = intent.getIntExtra("ms", 150).toLong()
                repeat(intent.getIntExtra("count", 1)) { i -> handler.postDelayed({ callback.onClick(x, y) }, i * gap) }
            }
        }
    }

    private companion object {
        const val PAN = "com.nothingmaps.car.PAN"
        const val PINCH = "com.nothingmaps.car.PINCH"
        const val FLING = "com.nothingmaps.car.FLING"
        const val TAP = "com.nothingmaps.car.TAP"
        val ACTIONS = listOf(PAN, PINCH, FLING, TAP)
    }
}
