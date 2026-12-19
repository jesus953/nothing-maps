package com.nothingmaps.feature.navigation.voice

import com.nothingmaps.core.model.AnnounceStage
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.CarConnectionState
import com.nothingmaps.core.model.CarVoiceMode
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationEvent
import com.nothingmaps.core.model.VoiceMute
import com.nothingmaps.core.ui.audio.HeraClips
import com.nothingmaps.feature.navigation.service.di.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * La voz de Hera durante la navegación (petición del cliente, 7-oct). Escucha [NavigationEngine.events] desde el
 * alcance de la aplicación, así que habla también con la pantalla apagada, y suena con frases grabadas ([HeraClips]).
 *
 * Dos ajustes independientes y el botón `altavoz` de la hoja de estado:
 * - [AppPreferences.voiceGuidance] «Indicaciones por voz»: «En doscientos metros, gira a la derecha», «Toma la primera
 *   salida», «Has llegado», «Te busco otro camino».
 * - [AppPreferences.heraPhrases] «Frases y avisos de Hera»: «Vamos para allá» (15 variantes al azar) al empezar y los
 *   avisos de radar ([phrase], lo usa `RadarController`).
 * - [muted]: silencia las dos cosas solo durante este viaje (se reinicia al empezar otro).
 * - [AppPreferences.carVoiceMode] «Voz en el coche»: con Android Auto conectado ([CarConnectionState]) deja pasar
 *   todo, solo los radares ([radar]), solo las maniobras ([guide]) o nada. Sin coche no cuenta.
 */
@Singleton
class NavVoice @Inject constructor(
    private val engine: NavigationEngine,
    private val clips: HeraClips,
    preferences: AppPreferences,
    private val car: CarConnectionState,
    @ApplicationScope private val scope: CoroutineScope,
) : VoiceMute {
    private val guidance: StateFlow<Boolean> = preferences.voiceGuidance.stateIn(scope, SharingStarted.Eagerly, true)
    private val chat: StateFlow<Boolean> = preferences.heraPhrases.stateIn(scope, SharingStarted.Eagerly, true)
    private val carMode: StateFlow<CarVoiceMode> = preferences.carVoiceMode.stateIn(scope, SharingStarted.Eagerly, CarVoiceMode.TODO)

    /** «Voz en el coche»: sin coche conectado, todo vale (mandan los otros ajustes). */
    private fun carAllows(vararg modes: CarVoiceMode): Boolean =
        !car.connected.value || carMode.value == CarVoiceMode.TODO || carMode.value in modes

    private val _muted = MutableStateFlow(false)
    override val muted: StateFlow<Boolean> = _muted.asStateFlow()

    private var arrivedSpoken = false
    private var lastAnnounced: Pair<Int, String>? = null

    init {
        scope.launch { engine.events.collect { onEvent(it) } }
    }

    override fun toggleMute() {
        _muted.value = !_muted.value
    }

    /** Frase de «charla» («Vamos para allá»): solo con «Frases y avisos de Hera», sin silenciar y, en el coche, con «Todo». */
    suspend fun phrase(vararg names: String) {
        if (!chat.value || _muted.value || !carAllows()) return
        withContext(Dispatchers.Main) { clips.play(*names) }
    }

    /** Aviso de radar, semáforo o tramo (lo usa `RadarController`): como [phrase], y en el coche también con «Solo radares». */
    suspend fun radar(vararg names: String) {
        if (!chat.value || _muted.value || !carAllows(CarVoiceMode.SOLO_RADARES)) return
        // Sin la frase grabada (la edición básica no lleva los clips de voz), al menos el «tin».
        withContext(Dispatchers.Main) { clips.play(*names) || clips.play("nav_tin") }
    }

    private suspend fun guide(vararg names: String) {
        // «Pitido suave»: con el coche conectado, cada indicación es un «tin» (res/raw/nav_tin.ogg, generado por
        // nosotros) en lugar de la frase de Hera.
        if (car.connected.value && carMode.value == CarVoiceMode.PITIDO) {
            if (guidance.value && !_muted.value) withContext(Dispatchers.Main) { clips.play("nav_tin", urgent = true) }
            return
        }
        if (!guidance.value || _muted.value || !carAllows(CarVoiceMode.SOLO_MANIOBRAS)) return
        // Sin la frase grabada (la edición básica no lleva los clips de voz), el «tin» de cada maniobra.
        withContext(Dispatchers.Main) { clips.play(*names, urgent = true) || clips.play("nav_tin", urgent = true) }
    }

    private suspend fun onEvent(event: NavigationEvent) {
        when (event) {
            is NavigationEvent.Started -> {
                _muted.value = false
                arrivedSpoken = false
                lastAnnounced = null
                phrase("hera_vamos_${(1..VAMOS_VARIANTS).random()}", "hera_vamos_1")
            }
            is NavigationEvent.Announce -> {
                // «Sigue recto» solo en el aviso cercano: en los otros dos sería hablar de más.
                if (event.maneuver.kind == ManeuverKind.RECTO && event.stage != AnnounceStage.CERCA) return
                // Lo que se avanza mientras empieza a hablar (≈ 1,2 s) no debe quedar dicho de más.
                val speedMps = (engine.state.value.speedKmh ?: 0) / 3.6
                val name = clipFor(event.maneuver, event.stage, event.distanceM - speedMps * SPEECH_LAG_S) ?: return
                // Una maniobra cercana al calcular la ruta dispara LEJOS y CERCA a la vez con la misma distancia:
                // la misma frase dos veces seguidas («En cincuenta metros, mantente a la izquierda» ×2). Una sola.
                val key = event.maneuverIndex to name
                if (key == lastAnnounced) return
                lastAnnounced = key
                if (event.maneuver.kind == ManeuverKind.LLEGADA && event.stage == AnnounceStage.AHORA) {
                    if (arrivedSpoken) return
                    arrivedSpoken = true
                    guide("hera_llegada_${(1..3).random()}", name)
                } else {
                    guide(name)
                }
            }
            is NavigationEvent.Rerouted -> guide("hera_recalculo_${(1..2).random()}")
            NavigationEvent.Arrived -> if (!arrivedSpoken) {
                arrivedSpoken = true
                guide("hera_llegada_${(1..3).random()}")
            }
            else -> Unit
        }
    }

    companion object {
        private const val VAMOS_VARIANTS = 15
        private const val SPEECH_LAG_S = 1.2
        private val DISTANCES = intArrayOf(50, 100, 150, 200, 300, 400)

        /**
         * Nombre de la frase grabada (`hera_nav_<acción>_<distancia|ahora>`) para una maniobra; la distancia se
         * redondea hacia abajo a la grabada (50…400 m). Rotondas con salida 1–5 dicen el número; si no, «entra en la
         * rotonda».
         */
        fun clipFor(maneuver: Maneuver, stage: AnnounceStage, distanceM: Double): String? {
            val action = when (maneuver.kind) {
                ManeuverKind.DERECHA -> "derecha"
                ManeuverKind.IZQUIERDA -> "izquierda"
                ManeuverKind.LEVE_DERECHA -> "leve_derecha"
                ManeuverKind.LEVE_IZQUIERDA -> "leve_izquierda"
                ManeuverKind.CAMBIO_SENTIDO -> "cambio_sentido"
                ManeuverKind.RECTO -> "recto"
                ManeuverKind.LLEGADA -> "llegada"
                ManeuverKind.ROTONDA -> maneuver.exitNumber?.takeIf { it in 1..5 }?.let { "rotonda_$it" } ?: "rotonda"
            }
            // La grabada inmediatamente por debajo (mejor «en cien» con 140 m que «en ciento cincuenta» con 110).
            val suffix = if (stage == AnnounceStage.AHORA) "ahora" else (DISTANCES.lastOrNull { it <= distanceM } ?: DISTANCES.first()).toString()
            return "hera_nav_${action}_$suffix"
        }
    }
}
