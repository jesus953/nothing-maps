package com.nothingmaps.feature.search.voice

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.nothingmaps.core.i18n.Lang
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estado de la hoja «Escuchando» (boceto F10-B). */
sealed interface VoiceState {
    data object Idle : VoiceState
    /** [partial]: lo reconocido hasta ahora; [onDevice]: reconocedor del propio móvil (sin conexión). */
    data class Listening(val partial: String, val onDevice: Boolean) : VoiceState
    /** No ha oído nada o no lo ha entendido: la hoja se queda abierta para volver a intentarlo. */
    data class NotHeard(val onDevice: Boolean) : VoiceState
    data class Done(val text: String) : VoiceState
    /** Sin reconocedor usable (no instalado, error del servicio): toca abrir la ventana de voz del sistema. */
    data object UseSystemDialog : VoiceState
}

/**
 * Envoltorio de [SpeechRecognizer] en el idioma de la interfaz (es-ES en español; plan-radares-voz.md §5). Primero el reconocedor del dispositivo (API 31+,
 * sin red; el Phone (2) lo trae con Android System Intelligence); si no tiene el idioma o falla, el de Google por red;
 * si tampoco, [VoiceState.UseSystemDialog] para que la pantalla abra `RecognizerIntent` (ventana de Google).
 * Debe usarse desde el hilo principal. [levels] guarda los últimos niveles de voz (0..1) para la onda de puntos.
 */
class VoiceRecognizer(private val context: Context) {

    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val _levels = MutableStateFlow(List(LEVEL_HISTORY) { 0f })
    val levels: StateFlow<List<Float>> = _levels.asStateFlow()

    /** El reconocedor ha detectado que hablas (`onBeginningOfSpeech`) y aún no ha terminado (`onEndOfSpeech`). */
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var heardVoice = false

    /**
     * Si en [SILENCE_TIMEOUT_MS] no llega ni voz ni texto, se corta: con el «Acceso al micrófono» de Android
     * bloqueado el servicio recibe silencio y no avisa nunca (visto en el Phone (2): `rec start … silenced`).
     * «Voz» = `onBeginningOfSpeech` (o nivel alto): el reconocedor del dispositivo no manda `onRmsChanged`, y
     * contar solo con el nivel cortaba a media frase (7-oct: oyó «centro comercial…» y se canceló).
     */
    private val silenceTimeout = Runnable {
        if (_state.value is VoiceState.Listening && (_state.value as VoiceState.Listening).partial.isEmpty() && !heardVoice) {
            val onDevice = (_state.value as VoiceState.Listening).onDevice
            recognizer?.cancel()
            release()
            _state.value = VoiceState.NotHeard(onDevice)
        }
    }

    /** «Reconocer la voz con Google» (Ajustes); por defecto, el del móvil sin conexión. */
    var preferOnline: Boolean = false

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = VoiceState.UseSystemDialog
            return
        }
        // Por defecto el del dispositivo (sin datos); con el ajuste y red, el de Google, más preciso con nombres.
        val onDevice = !(preferOnline && online()) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        startWith(onDevice)
    }

    private fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Termina de escuchar y entrega lo oído (el botón rojo de la hoja). */
    fun stop() {
        recognizer?.stopListening()
    }

    fun cancel() {
        recognizer?.cancel()
        release()
        _state.value = VoiceState.Idle
    }

    fun release() {
        _speaking.value = false
        handler.removeCallbacks(silenceTimeout)
        recognizer?.destroy()
        recognizer = null
    }

    private fun startWith(onDevice: Boolean) {
        release()
        _levels.value = List(LEVEL_HISTORY) { 0f }
        val created = runCatching {
            if (onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()
        if (created == null) {
            if (onDevice) startWith(false) else _state.value = VoiceState.UseSystemDialog
            return
        }
        recognizer = created
        heardVoice = false
        _state.value = VoiceState.Listening("", onDevice)
        created.setRecognitionListener(Listener(onDevice))
        created.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, onDevice)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            },
        )
        handler.postDelayed(silenceTimeout, SILENCE_TIMEOUT_MS)
    }

    private inner class Listener(private val onDevice: Boolean) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() {
            heardVoice = true
            _speaking.value = true
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            _speaking.value = false
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // El RMS que dan los reconocedores va de ≈ -2 dB (silencio) a ≈ 10 dB (voz alta).
            val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            if (level > 0.25f) heardVoice = true
            _levels.value = (_levels.value + level).takeLast(LEVEL_HISTORY)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults.best() ?: return
            if (_state.value is VoiceState.Listening) _state.value = VoiceState.Listening(text, onDevice)
        }

        override fun onResults(results: Bundle?) {
            val text = results.best() ?: lastPartial()
            _state.value = if (text.isNullOrBlank()) VoiceState.NotHeard(onDevice) else VoiceState.Done(text)
            release()
        }

        override fun onError(error: Int) {
            Log.i(TAG, "error $error (en el dispositivo: $onDevice)")
            when {
                error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    // El reconocedor del dispositivo a veces cierra con «sin coincidencia» habiendo dado ya texto
                    // parcial (visto el 7-oct): mejor buscar eso que decir «no te oigo».
                    val partial = lastPartial()
                    release()
                    _state.value = if (partial.isNullOrBlank()) VoiceState.NotHeard(onDevice) else VoiceState.Done(partial)
                }
                // Sin el paquete de idioma en el móvil (u otro fallo del reconocedor local): el de Google por red.
                onDevice -> startWith(false)
                else -> {
                    release()
                    _state.value = VoiceState.UseSystemDialog
                }
            }
        }
    }

    private fun lastPartial(): String? = (_state.value as? VoiceState.Listening)?.partial?.takeIf { it.isNotBlank() }

    private fun Bundle?.best(): String? =
        this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    companion object {
        /** Idioma del reconocimiento: el de la interfaz («es-ES» en español, «en-US», «pt-BR», «pt-PT»). */
        val LANGUAGE: String get() = Lang.current.locale.toLanguageTag()
        const val LEVEL_HISTORY = 30
        private const val SILENCE_TIMEOUT_MS = 8_000L
        private const val TAG = "VoiceSearch"

        /** Ventana de voz del sistema (Google) para cuando no hay reconocedor usable dentro de la app. */
        fun systemDialogIntent(prompt: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        }
    }
}
