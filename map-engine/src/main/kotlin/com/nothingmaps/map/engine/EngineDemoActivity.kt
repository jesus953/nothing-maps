package com.nothingmaps.map.engine

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.nothingmaps.map.data.TileStore
import okhttp3.OkHttpClient
import java.io.File

/**
 * Banco de pruebas del motor propio (fases 1–5 del brief de skins), fuera de la navegación normal de la app.
 *
 * ```
 * adb shell am start -n com.nothingmaps.app/com.nothingmaps.map.engine.EngineDemoActivity \
 *     --ef lat 40.4169 --ef lon -3.7035 --ef zoom 15 [--ef bearing 0] [--ef pitch 0] [--ez sobre_bloqueo true]
 * ```
 * Arriba a la izquierda sale el tiempo de fotograma (p50/p95) mientras se mueve el mapa; lo mismo va al logcat
 * con la etiqueta `MapEngine`.
 */
class EngineDemoActivity : Activity() {
    private lateinit var engine: MapEngine
    private lateinit var hud: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val s = engine.stats.summary()
            hud.text = "p50 %.1f ms · p95 %.1f ms · %.0f fps\n%s".format(s.p50, s.p95, s.fps, engine.debugInfo)
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Para medir por adb con el móvil bloqueado (solo enseña el mapa): --ez sobre_bloqueo true
        if (intent.getBooleanExtra("sobre_bloqueo", false)) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val store = TileStore(OkHttpClient(), File(cacheDir, "teselas-mvt"))
        engine = MapEngine(store)
        engine.setCamera(
            lat = intent.getFloatExtra("lat", 40.4169f).toDouble(),
            lon = intent.getFloatExtra("lon", -3.7035f).toDouble(),
            zoom = intent.getFloatExtra("zoom", 15f).toDouble(),
            bearing = intent.getFloatExtra("bearing", 0f).toDouble(),
            pitch = if (intent.hasExtra("pitch")) intent.getFloatExtra("pitch", 0f).toDouble() else null,
        )
        // Iconos, puntos y marco del panel: --ez hud true
        if (intent.getBooleanExtra("hud", false)) engine.setHudEnabled(true)
        // Hora de prueba: --ef sol <altitud del sol en grados> [--ez amanecer true]
        if (intent.hasExtra("sol")) {
            engine.setSkinContext(
                com.nothingmaps.map.engine.skin.SkinContext(
                    sunAltitudeDeg = intent.getFloatExtra("sol", 45f),
                    sunRising = intent.getBooleanExtra("amanecer", false),
                ),
            )
        }
        val root = FrameLayout(this)
        root.addView(EngineMapView(this, engine))
        hud = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(0xB0, 0, 0, 0))
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(16, 8, 16, 8)
        }
        root.addView(
            hud,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.START
                topMargin = 96
                leftMargin = 16
            },
        )
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onDestroy() {
        engine.destroy()
        super.onDestroy()
    }
}
