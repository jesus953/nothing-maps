package com.nothingmaps.feature.auto.voice

import android.os.Build
import androidx.car.app.CarContext
import kotlinx.coroutines.flow.StateFlow

/** Qué va contando [CarVoiceCapture] mientras escucha (boceto F10-D, plan-radares-voz.md §6.2). */
sealed interface CarVoiceCaptureState {
    data object Idle : CarVoiceCaptureState

    /** [partialText] es el texto parcial en vivo (`onPartialResults`); vacío nada más empezar. */
    data class Listening(val partialText: String = "") : CarVoiceCaptureState

    data class Done(val text: String) : CarVoiceCaptureState
    data object NotHeard : CarVoiceCaptureState

    /** Car API < 5 o Android < 13 (`RecognizerIntent.EXTRA_AUDIO_SOURCE` no existe antes): sin micro propio. */
    data object Unsupported : CarVoiceCaptureState
    data object PermissionDenied : CarVoiceCaptureState
}

/**
 * Captura de voz del coche (plan-radares-voz.md §6.2, boceto F10-D): micro propio con `CarAudioRecord` (Car API 5,
 * `RECORD_AUDIO`) → PCM 16 kHz mono por una tubería a `SpeechRecognizer` con `RecognizerIntent.EXTRA_AUDIO_SOURCE`
 * (Android 13+). Contrato aparte de la implementación real ([CarAudioRecordVoiceCapture]) para poder sustituirla en
 * los tests de [com.nothingmaps.feature.auto.voice.CarVoicePresenter] con un doble.
 */
interface CarVoiceCapture {
    val state: StateFlow<CarVoiceCaptureState>

    /** Nivel de voz 0..1 (≈ 10 Hz) para la onda de puntos; 0 en los dobles de prueba. */
    val level: StateFlow<Float> get() = kotlinx.coroutines.flow.MutableStateFlow(0f)
    fun start()
    fun stop()
}

/**
 * ¿Hay micro propio en este coche? Se comprueba ANTES de abrir [com.nothingmaps.feature.auto.voice.CarVoiceScreen]
 * (el botón micro de Inicio/Buscar/Navegación la usa para decidir si pulsarlo abre la pantalla de escucha o solo
 * recuerda «Di "Ok Google, navega a…"», plan-radares-voz.md §6.1): sin ella la pantalla se abriría y se cerraría
 * sola al instante.
 */
fun carVoiceSupported(carContext: CarContext): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && carContext.carAppApiLevel >= 5
