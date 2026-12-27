package com.nothingmaps.feature.auto.map

import android.content.Context
import android.view.View
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NavCamera
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.map.surface.SkinCamera
import com.nothingmaps.core.map.surface.SurfaceSkinLayer
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.map.data.TileStore
import com.nothingmaps.map.engine.EngineTextureView
import com.nothingmaps.map.engine.MapEngine
import com.nothingmaps.map.engine.RouteSpec
import com.nothingmaps.map.engine.skin.MapSkin
import com.nothingmaps.map.engine.skin.MinimapSkin
import com.nothingmaps.map.engine.skin.SkinContext
import com.nothingmaps.map.engine.skin.SkinSky
import com.nothingmaps.map.engine.skin.SkinWeather
import okhttp3.OkHttpClient
import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Una skin del motor propio (`:map-engine`) en la superficie del coche: un [EngineTextureView] encima del mapa de
 * MapLibre. De MapLibre se toma DÓNDE está el mapa (posición suavizada del vehículo, encuadres, lo que el usuario
 * arrastra) y el ajuste manual de zoom; el CÓMO se mira (altura, inclinación, retardo del rumbo) es el de la skin.
 * El motor vive lo que la capa; la vista se crea de nuevo con cada superficie.
 */
class EngineSkinLayer(appContext: Context, skin: MapSkin) : SurfaceSkinLayer {
    val engine = MapEngine(TileStore(http, File(appContext.cacheDir, "teselas-mvt")), skin)

    private var routesIn: List<RouteDisplay>? = null
    private var navigating = false
    private var mode = TravelMode.COCHE
    private var bearingDeg: Double? = null
    private var speedMps = 0f

    // Contexto dinámico (brief §2.5): hora fija (< 0 = la del sol de verdad) y clima fijo (null = el de Open-Meteo).
    private var hourFixed = -1f
    private var weatherFixed: SkinWeather? = null
    @Volatile private var weatherLive = SkinWeather.CLOUDY
    private var lat = Double.NaN
    private var lon = Double.NaN
    private var contextAtMs = 0L
    private var weatherAtMs = 0L
    private var weatherLat = 0.0
    private var weatherLon = 0.0
    @Volatile private var destroyed = false

    // Si el motor muere, su vista se esconde (ahora y en las que se creen después): se ve el mapa normal.
    @Volatile private var fatal = false
    override val isDead: Boolean get() = fatal
    private var view: java.lang.ref.WeakReference<View>? = null
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    init {
        engine.setHudEnabled(true)
        engine.onFatal = { e ->
            runCatching { com.nothingmaps.feature.auto.CarDiag.log(appContext, "MOTOR DE SKIN MUERTO: ${e.javaClass.simpleName}: ${e.message?.take(300)}") }
            // El motor ya no pinta: se quita su vista para que se vea el mapa normal de debajo en vez de una imagen
            // congelada (y nunca se cierra la app por ello).
            fatal = true
            mainHandler.post { view?.get()?.visibility = View.GONE }
        }
        // Icono de parado propio del usuario: Android/data/com.nothingmaps.app/files/iconpacks/logo.png
        appContext.getExternalFilesDir(null)?.let { File(it, "iconpacks/logo.png") }?.takeIf { it.isFile }?.let { engine.setUserLogo(it.path) }
        engine.setRouteColor(ROUTE_MISSION)
    }

    override fun createView(context: Context, density: Float): View =
        EngineTextureView(context, engine, density).also { v ->
            if (fatal) v.visibility = View.GONE
            view = java.lang.ref.WeakReference(v)
        }

    /** Ajustes de la skin dinámica: [hour] 0..24 o negativa = automática; [weather] "auto" o el id de un clima. */
    fun setDynamics(hour: Float, weather: String) {
        hourFixed = hour
        weatherFixed = SkinWeather.of(weather)
        pushContext(System.currentTimeMillis())
    }

    private fun pushContext(nowMs: Long) {
        contextAtMs = nowMs
        // Sin posición todavía se usa el sur de España: solo cambia unos minutos el amanecer.
        val la = if (lat.isNaN()) 37.2 else lat
        val lo = if (lon.isNaN()) -1.9 else lon
        val w = SkinContext.weights(weatherFixed ?: weatherLive)
        val h = hourFixed
        engine.setSkinContext(
            SkinContext(
                // Automática: el sol de verdad. Fijada: las horas del prototipo (amanecer a las 6:36, día de 9 a 16:36,
                // atardecer a las 19:06, noche desde las 21), para que «19:10 · atardecer» lo sea también en invierno.
                sunAltitudeDeg = if (h >= 0f) fixedAltitude(h) else SkinSky.sunAltitudeDeg(la, lo, nowMs).toFloat(),
                sunRising = if (h >= 0f) h < 12f else SkinSky.sunRising(la, lo, nowMs),
                clouds = w[0], rain = w[1], fogginess = w[2],
            ),
        )
    }

    /** Altitud del sol equivalente a una hora del reloj del prototipo (noche ≤ −6°, crepúsculo en +1°, día ≥ +8°). */
    private fun fixedAltitude(h: Float): Float = when {
        h < 5f || h >= 21f -> -20f
        h < 6.6f -> -6f + (h - 5f) / 1.6f * 7f
        h < 9f -> 1f + (h - 6.6f) / 2.4f * 7f
        h < 16.6f -> 45f
        h < 19.1f -> 8f - (h - 16.6f) / 2.5f * 7f
        else -> 1f - (h - 19.1f) / 1.9f * 7f
    }

    /**
     * Clima real de Open-Meteo (gratis y sin clave): cada 10 min o al moverse 5 km. Solo si no hay uno fijado, y solo
     * para saber si llueve: sin lluvia, el automático es nublado.
     */
    private fun refreshWeather(nowMs: Long) {
        if (weatherFixed != null || lat.isNaN()) return
        val moved = kotlin.math.abs(lat - weatherLat) > 0.045 || kotlin.math.abs(lon - weatherLon) > 0.055
        if (weatherAtMs != 0L && nowMs - weatherAtMs < 600_000L && !moved) return
        weatherAtMs = nowMs
        weatherLat = lat
        weatherLon = lon
        // Coordenadas redondeadas a ~1 km: para el clima sobra y no se manda la posición exacta.
        val url = String.format(
            java.util.Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=weather_code", lat, lon,
        )
        http.newCall(okhttp3.Request.Builder().url(url).build()).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: java.io.IOException) = Unit // sin red: se queda el último
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use { r ->
                    if (!r.isSuccessful || destroyed) return
                    val code = WEATHER_CODE.find(r.body.string())?.groupValues?.get(1)?.toIntOrNull() ?: return
                    // En automático (24-nov): nublado siempre, salvo que llueva de verdad. Despejado (y el
                    // resto) solo si lo fija él a mano.
                    val real = SkinWeather.ofWeatherCode(code)
                    weatherLive = if (real == SkinWeather.RAIN || real == SkinWeather.STORM) SkinWeather.RAIN else SkinWeather.CLOUDY
                    contextAtMs = 0L // el siguiente fotograma de cámara lo aplica
                }
            }
        })
    }

    override fun onCamera(camera: SkinCamera) {
        lat = camera.lat
        lon = camera.lon
        val now = System.currentTimeMillis()
        if (now - contextAtMs > 60_000L) {
            pushContext(now) // el sol se recalcula cada minuto
            refreshWeather(now)
        }
        if (camera.flat) {
            engine.fitCamera(camera.lat, camera.lon, camera.zoom, camera.bearing, camera.offsetXPx, camera.offsetYPx)
            return
        }
        // Zoom de MapLibre que correspondería sin que nadie haya tocado + / −: la diferencia es el ajuste manual.
        val base = if (navigating) NavCamera.followFor(mode, (speedMps * 3.6f).roundToInt()).zoom else EXPLORE_ZOOM
        if (camera.following) {
            // Como el prototipo: cada pulsación de + acerca un 15 % y cada − aleja un 18 %.
            val steps = (camera.zoom - base).roundToInt()
            val mul = if (steps >= 0) 0.85.pow(steps) else 1.18.pow(-steps)
            engine.driveCamera(
                camera.lat, camera.lon, bearingDeg ?: camera.bearing, if (navigating) speedMps else 0f, mul,
                camera.offsetXPx, camera.areaOffsetYPx,
            )
        } else if (camera.mirror) {
            // Móvil: el usuario mueve el mapa de debajo con los dedos; se calca su zoom para que el suelo siga al dedo.
            engine.fitCamera(camera.lat, camera.lon, camera.zoom, camera.bearing, camera.offsetXPx, camera.offsetYPx, pitch = 50.0)
        } else {
            freeMul = 2.0.pow(base - camera.zoom).coerceIn(0.35, 8.0)
            engine.freeCamera(camera.lat, camera.lon, camera.bearing, freeMul, camera.offsetXPx, camera.areaOffsetYPx)
        }
    }

    @Volatile private var freeMul = 1.0

    override fun groundPerPixel(heightPx: Int): FloatArray? {
        if (heightPx <= 0) return null
        // Cámara libre del motor (MapEngine.stepSkinCamera): altura 45 y alcance (85 + 60) × 0,75, por el zoom manual.
        val h = 45.0 * freeMul
        val reach = 108.75 * freeMul
        val d = kotlin.math.hypot(h, reach)
        val across = 2.0 * d * kotlin.math.tan(Math.toRadians(19.0)) / heightPx
        // Hacia arriba de la pantalla el suelo se ve tumbado: cada píxel son 1 / cos(inclinación) veces más metros.
        val along = across * d / h
        return floatArrayOf(across.toFloat(), along.toFloat())
    }

    override fun onScene(routes: List<RouteDisplay>, markers: MapMarkers) {
        if (routes !== routesIn) {
            routesIn = routes
            engine.setRoutes(
                routes.map { r ->
                    val ll = DoubleArray(r.geometry.size * 2)
                    r.geometry.forEachIndexed { i, p -> ll[i * 2] = p.lat; ll[i * 2 + 1] = p.lon }
                    RouteSpec(ll, primary = r.role == RouteRole.PRINCIPAL)
                },
            )
            routes.firstOrNull { it.role == RouteRole.PRINCIPAL }?.let { mode = it.mode }
        }
        val arrow = markers.navArrow
        val puck = markers.puck
        navigating = arrow != null
        // Con la tarjeta de maniobra arriba a la izquierda, el icono de parado va justo debajo de «Luego…».
        if (navigating) engine.setLogoAnchor(48f, 196f) else engine.setLogoAnchor(46f, 46f)
        when {
            arrow != null -> {
                bearingDeg = arrow.bearingDeg.toDouble()
                speedMps = arrow.speedMps ?: 0f
                engine.setVehicle(arrow.position.lat, arrow.position.lon, arrow.bearingDeg.toDouble())
            }
            puck != null -> {
                val heading = puck.courseDeg ?: puck.headingDeg
                bearingDeg = heading?.toDouble()
                speedMps = puck.speedMps ?: 0f
                engine.setVehicle(puck.position.lat, puck.position.lon, (heading ?: 0f).toDouble())
            }
            else -> {
                bearingDeg = null
                speedMps = 0f
                engine.setVehicle(null, null, 0.0)
            }
        }
        val dest = markers.destination
        engine.setDestination(dest?.lat, dest?.lon)
    }

    /** Variante de la ruta de la skin Minimapa: «Misión» (rosa) o «Destino» (azul). */
    fun setMission(mission: Boolean) = engine.setRouteColor(if (mission) ROUTE_MISSION else ROUTE_WAYPOINT)

    override fun destroy() {
        destroyed = true
        engine.destroy()
    }

    companion object {
        /** Un solo cliente HTTP para todas las capas: comparte conexiones y hilos. */
        private val http by lazy { OkHttpClient() }

        /** Skins que pinta el motor propio; "nothing" (o cualquier otra cosa) → null = el mapa de siempre. */
        fun forSkin(appContext: Context, id: String): EngineSkinLayer? = when (id) {
            SKIN_MINIMAP -> EngineSkinLayer(appContext, MinimapSkin())
            else -> null
        }

        const val SKIN_NOTHING = "nothing"
        const val SKIN_MINIMAP = "minimap"
        const val SKIN_BLOCKS = "blocks"

        /** Skins que se pueden elegir hoy, en el orden del selector. */
        val AVAILABLE = listOf(SKIN_NOTHING, SKIN_MINIMAP)

        private val WEATHER_CODE = Regex("\"current\"\\s*:\\s*\\{[^}]*\"weather_code\"\\s*:\\s*(\\d+)")

        const val ROUTE_MISSION = 0xFF5FAE
        /** «Destino»: el azul turquesa del minimapa de referencia (el prototipo usaba #4F9DFF). */
        const val ROUTE_WAYPOINT = 0x22DDF2

        /** Zoom de MapLibre de Inicio sin ajuste manual (`CarCameraPolicy.EXPLORE_ZOOM`). */
        private const val EXPLORE_ZOOM = 16.0
    }
}
