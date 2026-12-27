package com.nothingmaps.feature.auto.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.media.CarAudioRecord
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.CarMicSource
import com.nothingmaps.core.model.AppPreferences
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Implementación real de [CarVoiceCapture] (plan-radares-voz.md §6.2): `CarAudioRecord.create(carContext)` lee PCM
 * 16 kHz mono del micro del coche; un hilo de E/S lo vuelca por una tubería ([ParcelFileDescriptor.createPipe]) al
 * extremo de lectura que recibe `SpeechRecognizer` vía `RecognizerIntent.EXTRA_AUDIO_SOURCE` (en vez de que el
 * reconocedor abra el micro él mismo, que en el coche no existe como tal para la app). `AppPreferences.voiceOnline`
 * decide el reconocedor: en el dispositivo (por defecto, sin red) o el de Google.
 *
 * Nunca probada en el DHU por este agente (sin ADB, §"Reglas"): si la API real de `CarAudioRecord`/`RecognizerIntent`
 * no coincide exactamente con lo de aquí, el integrador verá el error de compilación al enlazar `:feature-auto`.
 */
class CarAudioRecordVoiceCapture(
    private val carContext: CarContext,
    private val preferences: AppPreferences,
    private val scope: CoroutineScope,
) : CarVoiceCapture {

    private val _state = MutableStateFlow<CarVoiceCaptureState>(CarVoiceCaptureState.Idle)
    override val state: StateFlow<CarVoiceCaptureState> = _state.asStateFlow()
    private val _level = MutableStateFlow(0f)
    override val level: StateFlow<Float> = _level.asStateFlow()

    private var audioRecord: CarAudioRecord? = null
    private var recognizer: SpeechRecognizer? = null
    private var pipe: Array<ParcelFileDescriptor>? = null
    private var pumpJob: Job? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val stopping = AtomicBoolean(false)

    /** Ya acabó de hablar: el bombeo cierra la tubería (fin del flujo) para que el reconocedor dé el resultado. */
    private val endOfAudio = AtomicBoolean(false)
    private var timeoutJob: Job? = null
    @Volatile private var lastPartial = ""
    @Volatile private var speechStarted = false

    override fun start() {
        if (!carVoiceSupported(carContext)) {
            _state.value = CarVoiceCaptureState.Unsupported
            return
        }
        if (carContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            carContext.requestPermissions(listOf(Manifest.permission.RECORD_AUDIO)) { approved, _ ->
                if (approved.contains(Manifest.permission.RECORD_AUDIO)) begin() else _state.value = CarVoiceCaptureState.PermissionDenied
            }
            return
        }
        begin()
    }

    override fun stop() {
        teardown()
        if (_state.value is CarVoiceCaptureState.Listening) _state.value = CarVoiceCaptureState.Idle
    }

    private fun begin() {
        stopping.set(false)
        endOfAudio.set(false)
        _state.value = CarVoiceCaptureState.Listening()
        // Ajuste del coche «Micrófono: del móvil»: sin CarAudioRecord, Android Auto no pone su capa de micro.
        val source = runCatching { runBlocking { preferences.carMicSource.first() } }.getOrDefault(CarMicSource.COCHE)
        if (source == CarMicSource.MOVIL) return beginPhoneMic()
        val record = runCatching { CarAudioRecord.create(carContext) }
            .onFailure { Log.w(TAG, "sin CarAudioRecord", it) }
            .getOrNull()
        if (record == null) {
            _state.value = CarVoiceCaptureState.Unsupported
            return
        }
        audioRecord = record
        if (!requestFocus()) {
            teardown()
            _state.value = CarVoiceCaptureState.Unsupported
            return
        }
        val pipeFds = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
        if (pipeFds == null) {
            teardown()
            _state.value = CarVoiceCaptureState.Unsupported
            return
        }
        pipe = pipeFds
        // Flow.first() es una suspend fun: la pantalla de voz no puede esperar a la preferencia antes de escuchar.
        val online = runCatching { runBlocking { preferences.voiceOnline.first() } }.getOrDefault(false)
        val onDevice = !online && SpeechRecognizer.isOnDeviceRecognitionAvailable(carContext)
        val speech = if (onDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(carContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(carContext)
        }
        recognizer = speech
        Log.i(TAG, "escuchando: ${if (onDevice) "en el dispositivo" else "Google"}, ${CarAudioRecord.AUDIO_CONTENT_SAMPLING_RATE} Hz")
        speech.setRecognitionListener(listener())
        lastPartial = ""
        speechStarted = false
        armTimeout(SILENCE_TIMEOUT_MS)
        record.startRecording()
        pumpJob = scope.launch(Dispatchers.IO) { pump(record, pipeFds[1]) }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !online)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipeFds[0])
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, CarAudioRecord.AUDIO_CONTENT_SAMPLING_RATE)
        }
        speech.startListening(intent)
    }

    /** Lo mismo con el micro del teléfono: el reconocedor graba él solo (sin tubería ni `CarAudioRecord`). */
    private fun beginPhoneMic() {
        if (!requestFocus()) {
            teardown()
            _state.value = CarVoiceCaptureState.Unsupported
            return
        }
        val online = runCatching { runBlocking { preferences.voiceOnline.first() } }.getOrDefault(false)
        val onDevice = !online && SpeechRecognizer.isOnDeviceRecognitionAvailable(carContext)
        val speech = if (onDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(carContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(carContext)
        }
        recognizer = speech
        Log.i(TAG, "escuchando con el micro del móvil: ${if (onDevice) "en el dispositivo" else "Google"}")
        speech.setRecognitionListener(listener())
        lastPartial = ""
        speechStarted = false
        armTimeout(SILENCE_TIMEOUT_MS)
        speech.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLanguage())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !online)
            },
        )
    }

    /** Hilo de E/S: vuelca el PCM de [record] al extremo de escritura de la tubería hasta que se pare o se corte. */
    private fun pump(record: CarAudioRecord, writeEnd: ParcelFileDescriptor) {
        val buffer = ByteArray(CarAudioRecord.AUDIO_CONTENT_BUFFER_SIZE)
        var total = 0L
        // Solo depuración: copia de lo que llega del micro del coche, para comprobar en el PC que trae voz.
        val debugCopy = if (carContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            runCatching { java.io.FileOutputStream(java.io.File(carContext.cacheDir, "car_mic.pcm")) }.getOrNull()
        } else {
            null
        }
        ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
            try {
                while (!stopping.get() && !endOfAudio.get()) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read <= 0) {
                        Log.w(TAG, "micro del coche: read=$read tras $total bytes")
                        break
                    }
                    if (total == 0L) Log.i(TAG, "micro del coche: primeros $read bytes")
                    total += read
                    _level.value = levelOf(buffer, read)
                    debugCopy?.write(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
            } catch (_: IOException) {
                // La tubería se cierra al parar (teardown): fin normal de la captura, no un fallo.
            } finally {
                runCatching { debugCopy?.close() }
                _level.value = 0f
            }
        }
    }

    /** RMS del PCM de 16 bits (little endian) → 0..1 en escala de dB, como `onRmsChanged` del móvil. */
    private fun levelOf(bytes: ByteArray, length: Int): Float {
        var sum = 0.0
        var n = 0
        var i = 0
        while (i + 1 < length) {
            val sample = (bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)
            sum += sample.toDouble() * sample
            n++
            i += 2
        }
        if (n == 0) return 0f
        val rms = kotlin.math.sqrt(sum / n)
        val db = 20 * kotlin.math.log10((rms / 32768.0).coerceAtLeast(1e-6))
        return ((db + 50) / 40).toFloat().coerceIn(0f, 1f) // −50 dBFS (silencio) … −10 dBFS (voz fuerte)
    }

    private fun listener(): RecognitionListener = object : RecognitionListener {
        override fun onResults(results: Bundle) {
            val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            Log.i(TAG, "resultado: «$text»")
            finish(text.ifBlank { lastPartial })
        }

        override fun onPartialResults(partialResults: Bundle) {
            val text = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) {
                lastPartial = text
                _state.value = CarVoiceCaptureState.Listening(text)
            }
        }

        override fun onError(error: Int) {
            Log.w(TAG, "error del reconocedor $error (parcial «$lastPartial»)")
            finish(lastPartial)
        }

        override fun onReadyForSpeech(params: Bundle?) { Log.i(TAG, "listo para hablar") }
        override fun onBeginningOfSpeech() {
            Log.i(TAG, "empieza a hablar")
            speechStarted = true
            armTimeout(SPEECH_TIMEOUT_MS) // ya habla: margen para terminar la frase
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            // Con el audio por tubería el reconocedor no da el resultado final hasta que se acaba el flujo (DHU 8-oct:
            // oía «gasolinera más cercana» y esperaba 10 s): se cierra la tubería y él termina solo. NO stopListening():
            // el resultado ya estaba listo y stopListening() lo tiraba con el error 5 (sin parciales del reconocedor
            // del dispositivo, «Sin resultados» con cualquier micro; coche real 8-oct, reproducido en el DHU).
            Log.i(TAG, "fin de la voz")
            if (endOfAudio.compareAndSet(false, true)) {
                runCatching { audioRecord?.stopRecording() } // fuera la capa de micro de Android Auto
            }
            armTimeout(END_GRACE_MS)
        }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    /** Termina con [text] (o «no te he oído» si está vacío). Idempotente: el primero que llega gana. */
    private fun finish(text: String) {
        if (stopping.get() && _state.value !is CarVoiceCaptureState.Listening) return
        teardown()
        _state.value = if (text.isBlank()) CarVoiceCaptureState.NotHeard else CarVoiceCaptureState.Done(text)
    }

    /**
     * Sin respuesta del reconocedor se quedaba en «Escuchando…» para siempre (DHU 8-oct): a los [ms] sin noticias
     * se cierra con lo último oído, como la voz del móvil.
     */
    private fun armTimeout(ms: Long) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            kotlinx.coroutines.delay(ms)
            Log.w(TAG, "tiempo agotado (${if (speechStarted) "hablando" else "sin voz"}), parcial «$lastPartial»")
            finish(lastPartial)
        }
    }

    /** `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE` (plan-radares-voz.md §6.2): calla cualquier otro sonido mientras escucha. */
    private fun requestFocus(): Boolean {
        val manager = carContext.getSystemService(AudioManager::class.java) ?: return false
        audioManager = manager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attributes)
            .build()
        focusRequest = request
        return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun teardown() {
        stopping.set(true)
        timeoutJob?.cancel()
        timeoutJob = null
        pumpJob?.cancel()
        pumpJob = null
        runCatching { audioRecord?.stopRecording() } // CarAudioRecord no tiene close(): solo start/stopRecording.
        audioRecord = null
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        pipe?.forEach { runCatching { it.close() } }
        pipe = null
        focusRequest?.let { request -> audioManager?.abandonAudioFocusRequest(request) }
        focusRequest = null
        audioManager = null
    }

    private companion object {
        const val TAG = "CarVoiceCapture"
        const val SILENCE_TIMEOUT_MS = 8_000L
        const val SPEECH_TIMEOUT_MS = 12_000L
        const val END_GRACE_MS = 3_000L
    }
}

/** Idioma del reconocimiento: el de la interfaz («es-ES» en español, «en-US», «pt-BR», «pt-PT»). */
private fun recognitionLanguage(): String = Lang.current.locale.toLanguageTag()
