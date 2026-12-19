package com.nothingmaps.feature.auto.mirror

import android.graphics.Point
import android.graphics.PointF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.Surface
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.SurfaceBorrower
import com.nothingmaps.core.model.LocationProvider
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * Espejo de pantalla (T8.11, petición del cliente; tipo AAMirror): el coche enseña la pantalla del móvil y los toques
 * del coche se repiten en el móvil ([MirrorTouchService]). Se entra con el gesto secreto (7 toques en «Versión» de los
 * ajustes del coche) y primero sale un aviso.
 *
 * Pasos: aviso → permiso «Compartir pantalla» en el móvil ([MirrorSession.request]) → el mapa presta la superficie
 * ([CarMap.lendSurface]) y una pantalla virtual de la captura (espejo del móvil, encajado con bandas) pinta en ella.
 * «Salir» (o atrás) devuelve la superficie al mapa y para la captura.
 *
 * Solo con el coche parado ([ParkedGate], velocidad GPS del móvil): en marcha la superficie vuelve al mapa, los
 * toques dejan de llegar al móvil y la tarjeta dice que está en pausa; al parar, vuelve solo. Es la misma plantilla
 * de navegación en los dos casos (un refresco, no un paso nuevo para el límite de plantillas de Android Auto).
 */
class CarMirrorScreen(
    carContext: CarContext,
    private val carMap: CarMap,
    private val location: LocationProvider,
) : Screen(carContext) {

    private val app = carContext.applicationContext
    private var accepted = false
    private var renderer: Renderer? = null
    private val gate = ParkedGate()

    init {
        lifecycleScope.launch {
            if (!location.hasPermission()) return@launch
            location.fixes().collect { fix ->
                if (gate.onFix(fix.speedMps, fix.timeMs)) {
                    Log.i(TAG, if (gate.parked) "parado: espejo de vuelta" else "en marcha: espejo en pausa")
                    renderer?.let { carMap.lendSurface(if (gate.parked) it else null) }
                    invalidate()
                }
            }
        }
        lifecycleScope.launch {
            MirrorSession.state.collect { state ->
                when (state) {
                    is MirrorSession.State.Active -> startMirror(state.projection)
                    MirrorSession.State.Idle -> if (renderer != null) screenManager.pop()
                    else -> Unit
                }
                invalidate()
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                carMap.lendSurface(null)
                renderer?.release()
                renderer = null
                MirrorSession.stop(app)
            }
        })
    }

    override fun onGetTemplate(): Template {
        if (!accepted) {
            return MessageTemplate.Builder(carContext.getString(R.string.mirror_aviso))
                .setTitle(carContext.getString(R.string.mirror_titulo))
                .setHeaderAction(Action.BACK)
                .addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.mirror_activar))
                        .setFlags(Action.FLAG_PRIMARY)
                        .setOnClickListener {
                            accepted = true
                            MirrorSession.request(app)
                            invalidate()
                        }
                        .build(),
                )
                .build()
        }
        return when (MirrorSession.state.value) {
            is MirrorSession.State.Active -> NavigationTemplate.Builder()
                .setActionStrip(ActionStrip.Builder().addAction(salir()).build())
                .apply {
                    if (!gate.parked) {
                        setNavigationInfo(MessageInfo.Builder(carContext.getString(R.string.mirror_en_marcha)).build())
                    }
                }
                .build()
            MirrorSession.State.Denied -> MessageTemplate.Builder(carContext.getString(R.string.mirror_denegado))
                .setTitle(carContext.getString(R.string.mirror_titulo))
                .setHeaderAction(Action.BACK)
                .addAction(
                    Action.Builder()
                        .setTitle(carContext.getString(R.string.car_reintentar))
                        .setOnClickListener { MirrorSession.request(app) }
                        .build(),
                )
                .build()
            else -> MessageTemplate.Builder(carContext.getString(R.string.mirror_acepta_en_movil))
                .setTitle(carContext.getString(R.string.mirror_titulo))
                .setHeaderAction(Action.BACK)
                .setLoading(true)
                .build()
        }
    }

    private fun salir(): Action =
        Action.Builder()
            .setTitle(carContext.getString(R.string.car_salir))
            .setOnClickListener { screenManager.pop() }
            .build()

    private fun startMirror(projection: MediaProjection) {
        if (renderer != null) return
        val r = Renderer(projection)
        renderer = r
        if (gate.parked) carMap.lendSurface(r)
        if (!MirrorTouchService.enabled) {
            CarToast.makeText(carContext, carContext.getString(R.string.mirror_sin_toques), CarToast.LENGTH_LONG).show()
            MirrorSession.notifyTouchesOff(app)
        }
    }

    /**
     * Pinta la captura en la superficie del coche. Una `MediaProjection` solo admite UNA pantalla virtual: si la
     * superficie cambia (pantalla partida, volver a la app) se le cambia la superficie y el tamaño a la misma.
     */
    private inner class Renderer(private val projection: MediaProjection) : SurfaceBorrower {
        private var display: VirtualDisplay? = null
        private var widthPx = 0
        private var heightPx = 0
        private val handler = Handler(Looper.getMainLooper())
        private var scrollX = 0f
        private var scrollY = 0f
        private val flushScroll = Runnable { flush() }

        override fun onSurface(surface: Surface?, widthPx: Int, heightPx: Int, densityDpi: Int) {
            val current = display
            if (surface == null) {
                current?.surface = null
                return
            }
            this.widthPx = widthPx
            this.heightPx = heightPx
            if (current == null) {
                display = runCatching {
                    projection.createVirtualDisplay(
                        "NothingMapsEspejo", widthPx, heightPx, densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null,
                    )
                }.onFailure { Log.w(TAG, "no se pudo crear el espejo: $it") }.getOrNull()
                Log.i(TAG, "espejo ${widthPx}x$heightPx @$densityDpi dpi")
            } else {
                current.resize(widthPx, heightPx, densityDpi)
                current.surface = surface
            }
        }

        override fun onClick(x: Float, y: Float) {
            val p = toPhone(x, y) ?: return
            MirrorTouchService.tap(p.x, p.y)
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            scrollX += distanceX
            scrollY += distanceY
            handler.removeCallbacks(flushScroll)
            handler.postDelayed(flushScroll, SCROLL_IDLE_MS)
        }

        /** Fin del arrastre: un deslizamiento en el móvil desde el centro, con lo que se ha movido el dedo. */
        private fun flush() {
            val (pw, ph) = phoneSize()
            val scale = scale(pw, ph)
            if (scale <= 0f) return
            val cx = pw / 2f
            val cy = ph / 2f
            // El coche manda lo que se ha movido la vista (distance = antes − ahora): el dedo va al revés.
            val ex = (cx - scrollX / scale).coerceIn(1f, pw - 1f)
            val ey = (cy - scrollY / scale).coerceIn(1f, ph - 1f)
            scrollX = 0f
            scrollY = 0f
            MirrorTouchService.swipe(cx, cy, ex, ey, SWIPE_MS)
        }

        fun release() {
            handler.removeCallbacks(flushScroll)
            display?.release()
            display = null
        }

        /** Punto del coche → punto del móvil (la imagen va encajada y centrada, con bandas). Null fuera de la imagen. */
        private fun toPhone(x: Float, y: Float): PointF? {
            val (pw, ph) = phoneSize()
            val s = scale(pw, ph)
            if (s <= 0f) return null
            val ox = (widthPx - pw * s) / 2f
            val oy = (heightPx - ph * s) / 2f
            val px = (x - ox) / s
            val py = (y - oy) / s
            if (px < 0 || py < 0 || px > pw || py > ph) return null
            return PointF(px, py)
        }

        private fun scale(pw: Int, ph: Int): Float =
            if (pw <= 0 || ph <= 0 || widthPx <= 0) 0f else min(widthPx / pw.toFloat(), heightPx / ph.toFloat())

        @Suppress("DEPRECATION") // getRealSize: el tamaño real de la pantalla del móvil en su giro actual
        private fun phoneSize(): Pair<Int, Int> {
            val display = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: return 0 to 0
            val size = Point()
            display.getRealSize(size)
            return size.x to size.y
        }
    }

    private companion object {
        const val TAG = "Espejo"
        const val SCROLL_IDLE_MS = 60L
        const val SWIPE_MS = 180L
    }
}
