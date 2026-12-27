package com.nothingmaps.feature.auto.demo

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.NavArrowMarker
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteRequest
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapScene
import com.nothingmaps.feature.auto.settings.CarSettingsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Modo demo de las skins: el coche «conduce solo» por una ruta real del centro de Madrid, sin GPS ni navegación de verdad, para
 * ver la cámara moverse, los giros y (con los ajustes de hora y clima) el día, la noche, la lluvia y la niebla.
 * La posición avanza como en el prototipo (`step()` de minimapa/app.js): acelera, frena antes de cada maniobra, se
 * para 4 s al llegar y vuelve a empezar. Pinta por el mismo camino que la navegación real (escena + tarjetas).
 */
class CarSkinDemoScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
) : Screen(carContext) {

    private val format = FormatUseCase()
    private var mission = true
    private var route: Route? = null
    private val clips by lazy { com.nothingmaps.core.ui.audio.HeraClips(carContext.applicationContext) }
    private var voiceMode = com.nothingmaps.core.model.CarVoiceMode.TODO
    private val said = HashSet<String>()
    private var cum = DoubleArray(0)

    init {
        // Al mover el mapa a mano aparece «Recentrar» en la tira de mapa (y se va al volver a seguir a la flecha).
        com.nothingmaps.feature.auto.map.CarMapActions.invalidateOnFollowingChange(this, carMap)
        lifecycleScope.launch { deps.prefs.skinRouteMission.collect { mission = it; invalidate() } }
        lifecycleScope.launch { deps.prefs.carVoiceMode.collect { voiceMode = it } }
        lifecycleScope.launch { run() }
    }

    private suspend fun run() {
        val request = RouteRequest(
            origin = Waypoint(ORIGIN, "Demo"),
            destination = Waypoint(DESTINATION, carContext.getString(R.string.car_demo_destino)),
            mode = TravelMode.COCHE,
        )
        val result = deps.routing.routes(request)
        result.exceptionOrNull()?.let { android.util.Log.w("NothingCar", "demo: la ruta ha fallado", it) }
        val r = result.getOrNull()?.firstOrNull()
        android.util.Log.i("NothingCar", "demo: ruta de ${r?.geometry?.size ?: 0} puntos y ${r?.lengthM?.toInt() ?: 0} m")
        if (r == null || r.geometry.size < 2) {
            CarToast.makeText(carContext, carContext.getString(R.string.car_demo_sin_ruta), CarToast.LENGTH_LONG).show()
            screenManager.pop()
            return
        }
        route = r
        cum = DoubleArray(r.geometry.size)
        for (i in 1 until r.geometry.size) cum[i] = cum[i - 1] + meters(r.geometry[i - 1], r.geometry[i])
        val total = cum.last()
        val startedAt = System.currentTimeMillis()
        var s = 0.0
        var v = 0.0
        var arrivedFor = 0.0
        var last = System.nanoTime()
        while (true) {
            delay(TICK_MS)
            val now = System.nanoTime()
            val dt = min(0.25, (now - last) / 1e9)
            last = now
            // La demo solo avanza y suena mientras es la pantalla que se ve: si se sale de ella sin cerrarla (otra
            // pantalla encima, Android Auto en otra app) se queda quieta y callada. Antes seguía sonando de fondo.
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) continue
            // Velocidad objetivo: la máxima, limitada por la próxima maniobra y por el destino.
            val next = r.maneuvers.firstOrNull { it.offsetM > s + 0.5 && it.kind != ManeuverKind.RECTO }
            var vt = V_MAX
            if (next != null && next.kind != ManeuverKind.LLEGADA) vt = min(vt, 7.0 + max(0.0, next.offsetM - s - 4.0) * 0.42)
            vt = min(vt, max(0.0, total - s - 0.3) * 0.45)
            v += (vt - v) * min(1.0, dt * (if (vt < v) 2.0 else 0.9))
            if (v < 0.02 && vt == 0.0) v = 0.0
            s = min(total, s + v * dt)
            if (s >= total - 0.6) {
                arrivedFor += dt
                if (arrivedFor > 4.0) { s = 0.0; v = 0.0; arrivedFor = 0.0 }
            }
            if (s < 1.0 && said.isNotEmpty()) said.clear() // vuelta nueva
            announce(next, s)
            val pos = pointAt(r, s)
            val ahead = pointAt(r, min(total, s + 3.0))
            val bearing = if (s < total - 3.0) bearing(pos, ahead) else bearing(pointAt(r, total - 3.0), pointAt(r, total))
            carMap.setScene(
                CarMapScene.Navigation(
                    route = RouteDisplay(r.id, r.mode, r.geometry, RouteRole.PRINCIPAL, traveledM = s),
                    arrow = NavArrowMarker(pos, bearing.toFloat(), v.toFloat()),
                    speedKmh = (v * 3.6).toInt(),
                    panel = panel(r, s, total, v, startedAt),
                ),
            )
        }
    }

    private fun panel(r: Route, s: Double, total: Double, v: Double, startedAt: Long): SurfacePanel.Navigation {
        val arrived = s >= total - 0.6
        val upcoming = r.maneuvers.filter { it.offsetM > s + 0.5 }
        val step = upcoming.firstOrNull()
        val next = upcoming.getOrNull(1)
        val remaining = total - s
        val remainingS = if (r.lengthM > 0) r.durationS * remaining / r.lengthM else 0.0
        return SurfacePanel.Navigation(
            kind = if (arrived) ManeuverKind.LLEGADA else step?.kind ?: ManeuverKind.RECTO,
            distanceText = if (arrived || step == null) "" else format.distance(step.offsetM - s),
            streetName = if (arrived) carContext.getString(R.string.car_demo_destino) else step?.streetName ?: step?.instruction,
            nextKind = next?.kind?.takeIf { !arrived },
            nextStreetName = next?.streetName,
            recalculating = false,
            arrivalTime = format.clock(System.currentTimeMillis() + (remainingS * 1000).toLong(), ZoneId.systemDefault()),
            summary = "",
            voiceMuted = true,
            onClose = { screenManager.pop() },
            onVoice = {},
            nextLabel = next?.kind?.let { carContext.getString(nextLabel(it)) }.orEmpty(),
            remainingMin = if (arrived) "0" else max(1, kotlin.math.ceil(remainingS / 60.0).toInt()).toString(),
            remainingKm = String.format(Lang.current.locale, "%.1f", remaining / 1000.0),
            arrivalLabel = carContext.getString(R.string.car_mm_llegada),
            minLabel = carContext.getString(R.string.car_mm_min),
            kmLabel = carContext.getString(R.string.car_mm_km),
        )
    }

    /**
     * Para probar el audio sin salir a la calle: antes de cada maniobra suena lo que toque según «Voz en el coche» —
     * la frase de Hera (a 200 m y en el giro) o el pitido suave. Mismos clips que la navegación real.
     */
    private fun announce(next: com.nothingmaps.core.model.Maneuver?, s: Double) {
        val mode = voiceMode
        if (mode == com.nothingmaps.core.model.CarVoiceMode.NADA || mode == com.nothingmaps.core.model.CarVoiceMode.SOLO_RADARES) return
        val beep = mode == com.nothingmaps.core.model.CarVoiceMode.PITIDO
        if (said.add("vamos") && !beep) clips.play("hera_vamos_1")
        val m = next ?: return
        val left = m.offsetM - s
        val action = when (m.kind) {
            ManeuverKind.DERECHA -> "derecha"
            ManeuverKind.IZQUIERDA -> "izquierda"
            ManeuverKind.LEVE_DERECHA -> "leve_derecha"
            ManeuverKind.LEVE_IZQUIERDA -> "leve_izquierda"
            ManeuverKind.CAMBIO_SENTIDO -> "cambio_sentido"
            ManeuverKind.ROTONDA -> m.exitNumber?.takeIf { it in 1..5 }?.let { "rotonda_$it" } ?: "rotonda"
            ManeuverKind.LLEGADA -> "llegada"
            ManeuverKind.RECTO -> return
        }
        val key = "${m.shapeIndex}"
        if (left in 150.0..230.0 && said.add("$key-lejos")) {
            if (beep) clips.play("nav_tin", urgent = true) else (clips.play("hera_nav_${action}_200", urgent = true) || clips.play("nav_tin", urgent = true))
        } else if (left < 28.0 && said.add("$key-ahora")) {
            if (beep) clips.play("nav_tin", urgent = true) else (clips.play("hera_nav_${action}_ahora", urgent = true) || clips.play("nav_tin", urgent = true))
        }
    }

    private fun nextLabel(kind: ManeuverKind): Int = when (kind) {
        ManeuverKind.DERECHA, ManeuverKind.LEVE_DERECHA -> R.string.car_mm_luego_derecha
        ManeuverKind.IZQUIERDA, ManeuverKind.LEVE_IZQUIERDA -> R.string.car_mm_luego_izquierda
        ManeuverKind.ROTONDA -> R.string.car_mm_luego_rotonda
        ManeuverKind.CAMBIO_SENTIDO -> R.string.car_mm_luego_vuelta
        ManeuverKind.LLEGADA -> R.string.car_mm_destino
        ManeuverKind.RECTO -> R.string.car_mm_luego_recto
    }

    private fun pointAt(r: Route, s: Double): LatLng {
        var lo = 0
        var hi = cum.size - 1
        while (hi - lo > 1) {
            val m = (lo + hi) ushr 1
            if (cum[m] < s) lo = m else hi = m
        }
        val t = ((s - cum[lo]) / max(1e-6, cum[hi] - cum[lo])).coerceIn(0.0, 1.0)
        val a = r.geometry[lo]
        val b = r.geometry[hi]
        return LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    private fun meters(a: LatLng, b: LatLng): Double {
        val dy = (b.lat - a.lat) * 111_320.0
        val dx = (b.lon - a.lon) * 111_320.0 * cos(Math.toRadians((a.lat + b.lat) / 2))
        return kotlin.math.hypot(dx, dy)
    }

    private fun bearing(a: LatLng, b: LatLng): Double {
        val dy = b.lat - a.lat
        val dx = (b.lon - a.lon) * cos(Math.toRadians(a.lat))
        return (Math.toDegrees(atan2(dx, dy)) + 360.0) % 360.0
    }

    override fun onGetTemplate(): Template {
        // Misión (rosa) / Destino (turquesa): la variante de la ruta de la skin (brief §4.3).
        val variant = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.ruta))
            .setOnClickListener {
                val next = !mission
                lifecycleScope.launch { deps.prefs.setSkinRouteMission(next) }
                CarToast.makeText(
                    carContext,
                    carContext.getString(if (next) R.string.car_ruta_mision_larga else R.string.car_ruta_destino_larga),
                    CarToast.LENGTH_SHORT,
                ).show()
            }
            .build()
        // Hora, clima, voz y skin están en ⚙.
        val settings = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.ajustes))
            .setOnClickListener { screenManager.push(CarSettingsScreen(carContext, deps, carMap)) }
            .build()
        val exit = Action.Builder()
            .setTitle(carContext.getString(R.string.car_salir))
            .setOnClickListener { screenManager.pop() }
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(settings).addAction(variant).addAction(exit).build())
            .apply { com.nothingmaps.feature.auto.map.CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(com.nothingmaps.feature.auto.map.CarMapActions.panModeListener)
            .build()
    }

    private companion object {
        const val TICK_MS = 100L
        /** Velocidad máxima de la demo: ~72 km/h (el prototipo va a 24 unidades por segundo en avenidas largas). */
        const val V_MAX = 20.0

        // Recorrido por el centro de Madrid (~1,7 km): de la plaza de España por la Gran Vía, a la izquierda por
        // Alcalá y a la derecha por Marqués de Cubas (comprobado con Valhalla: tres giros, ~6 min).
        val ORIGIN = LatLng(40.4232, -3.7118)
        val DESTINATION = LatLng(40.4172, -3.6960)
    }
}
