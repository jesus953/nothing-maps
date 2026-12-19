package com.nothingmaps.core.ui.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log

/**
 * Frases grabadas con la voz de Hera (XTTS-v2 en el PC, `tools/voz/generar_frases.py`) que viajan en el APK como
 * `res/raw/hera_*.ogg`: suenan igual que Hera sin gastar nada en el móvil. [play] devuelve `false` si la frase no existe
 * (p. ej. aún sin generar) para que quien llame use el TTS del sistema. Una cola: si llega otra mientras habla, espera.
 * La voz va como guía de navegación y pide foco «transitorio, bajando el volumen» (la música baja, no se para).
 */
class HeraClips(context: Context) {

    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()
    private val queue = ArrayDeque<Int>()
    private var player: MediaPlayer? = null

    /** ¿Existe la frase [name] (sin extensión, p. ej. `hera_radar_500_80`)? */
    fun has(name: String): Boolean = rawId(name) != 0

    /**
     * Primera frase que exista de [names] (variantes al azar ya barajadas por quien llama). [urgent]: las indicaciones de
     * giro tiran lo que esté esperando en la cola (deja acabar la que suena) para no llegar tarde detrás de otra frase.
     */
    fun play(vararg names: String, urgent: Boolean = false): Boolean {
        val id = names.asSequence().map(::rawId).firstOrNull { it != 0 } ?: return false
        if (urgent) queue.clear()
        queue.addLast(id)
        if (player == null) next()
        return true
    }

    private fun next() {
        val id = queue.removeFirstOrNull()
        if (id == null) {
            audio?.abandonAudioFocusRequest(focus)
            return
        }
        audio?.requestAudioFocus(focus)
        val mp = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attributes)
                app.resources.openRawResourceFd(id).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                prepare()
            }
        }.onFailure { Log.w(TAG, "no se pudo reproducir $id", it) }.getOrNull()
        if (mp == null) {
            next()
            return
        }
        player = mp
        mp.setOnCompletionListener {
            it.release()
            player = null
            next()
        }
        mp.start()
    }

    @SuppressLint("DiscouragedApi") // las frases se generan fuera de Gradle; buscarlas por nombre evita romper si falta alguna
    private fun rawId(name: String): Int = app.resources.getIdentifier(name, "raw", app.packageName)

    private companion object {
        const val TAG = "HeraClips"
    }
}
