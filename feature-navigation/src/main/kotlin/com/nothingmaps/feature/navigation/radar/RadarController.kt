package com.nothingmaps.feature.navigation.radar

import com.nothingmaps.core.domain.navigation.SpeedCameraAlerts
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.RadarFeed
import com.nothingmaps.core.model.RadarVoiceCue
import com.nothingmaps.core.model.SpeedCamera
import com.nothingmaps.core.model.SpeedCameraKind
import com.nothingmaps.core.model.SpeedCameraRepository
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.navigation.service.di.ApplicationScope
import com.nothingmaps.feature.navigation.voice.NavVoice
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Radares durante la navegación en coche (plan-radares-voz.md §3, siempre activos al navegar): con cada ruta nueva
 * carga los radares de su entorno y crea [SpeedCameraAlerts]; en cada estado publica el aviso vigente ([alert]) y dice
 * con la voz de Hera lo que toque. [cameras] queda a mano para pintarlos en el mapa.
 *
 * De alcance de aplicación (A1): sigue al motor él solo desde que se crea (lo crea `AndroidNavigationSessionController`),
 * así que el aviso existe también en el coche con la pantalla del móvil cerrada, y la voz suena una sola vez aunque
 * miren el móvil y el coche a la vez.
 */
@Singleton
class RadarController @Inject constructor(
    private val repository: SpeedCameraRepository,
    private val voice: NavVoice,
    engine: NavigationEngine,
    @ApplicationScope scope: CoroutineScope,
) : RadarFeed {
    private var routeId: String? = null
    private var alerts: SpeedCameraAlerts? = null

    private val _alert = MutableStateFlow<RadarAlert?>(null)
    override val alert: StateFlow<RadarAlert?> = _alert.asStateFlow()

    /** Posiciones para el mapa (la misma lista mientras no cambie la ruta: el mapa no se repinta en cada tick). */
    private val _cameras = MutableStateFlow<List<LatLng>>(emptyList())
    override val cameras: StateFlow<List<LatLng>> = _cameras.asStateFlow()

    init {
        scope.launch {
            engine.state.collect { state -> _alert.value = runCatching { onState(state) }.getOrNull() }
        }
    }

    internal suspend fun onState(state: NavigationState, nowMs: Long = System.currentTimeMillis()): RadarAlert? {
        if (state.phase == NavPhase.INACTIVA) {
            // Fin de la sesión: la próxima (aunque repita ruta) vuelve a avisar de todos los radares.
            routeId = null
            alerts = null
            _cameras.value = emptyList()
            return null
        }
        if (state.mode != TravelMode.COCHE || state.phase != NavPhase.NAVEGANDO) return null
        val route = state.route ?: return null
        if (route.id != routeId) {
            routeId = route.id
            val lats = route.geometry.map { it.lat }
            val lons = route.geometry.map { it.lon }
            if (lats.isEmpty()) return null
            val found: List<SpeedCamera> = repository.inBounds(lats.min() - PAD, lons.min() - PAD, lats.max() + PAD, lons.max() + PAD)
            alerts = SpeedCameraAlerts(route, found).also { a ->
                _cameras.value = a.points.map { it.camera.position } + a.sections.flatMap { listOfNotNull(it.camera.position, it.camera.end) }
            }
        }
        val update = alerts?.update(state.traveledM, state.speedKmh ?: derivedSpeed(state.traveledM, nowMs), nowMs) ?: return null
        update.cues.forEach { speak(it) }
        return update.alert
    }

    private var lastTraveledM = 0.0
    private var lastMs = 0L
    private var smoothedKmh: Double? = null

    /**
     * Velocidad por avance sobre la ruta cuando el fix no la trae (GPS simulado, algunos chips): sin ella el motor
     * creía ir a 0 km/h, avisaba a 300 m en vez de a 800 y nunca decía «levanta el pie» (prueba del 7-oct).
     */
    private fun derivedSpeed(traveledM: Double, nowMs: Long): Int? {
        val dt = (nowMs - lastMs) / 1000.0
        val dd = traveledM - lastTraveledM
        lastTraveledM = traveledM
        lastMs = nowMs
        if (dt <= 0.2 || dt > 5.0 || dd < 0) return smoothedKmh?.toInt()
        val kmh = dd / dt * 3.6
        smoothedKmh = smoothedKmh?.let { it + (kmh - it) * 0.4 } ?: kmh
        return smoothedKmh?.toInt()
    }

    private suspend fun speak(cue: RadarVoiceCue) {
        when (cue) {
            is RadarVoiceCue.Approaching -> {
                val base = if (cue.kind == SpeedCameraKind.SEMAFORO) "hera_semaforo_${cue.bucketM}" else "hera_radar_${cue.bucketM}"
                val withLimit = cue.limitKmh?.takeIf { cue.kind != SpeedCameraKind.SEMAFORO }?.let { "${base}_$it" }
                voice.radar(*listOfNotNull(withLimit, base).toTypedArray())
            }
            is RadarVoiceCue.SectionStart -> voice.radar(*listOfNotNull(cue.limitKmh?.let { "hera_tramo_$it" }, "hera_tramo").toTypedArray())
            RadarVoiceCue.SectionEnd -> voice.radar("hera_tramo_fin")
            RadarVoiceCue.OverLimit -> voice.radar("hera_exceso")
        }
    }

    private companion object {
        /** Margen del rectángulo de la ruta (≈ 1 km) para no dejar fuera radares en las curvas del borde. */
        const val PAD = 0.01
    }
}
