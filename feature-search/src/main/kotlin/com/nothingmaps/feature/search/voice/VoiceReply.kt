package com.nothingmaps.feature.search.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.ui.audio.HeraClips
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * La voz que contesta (petición del cliente, 7-oct): la de Hera, cercana y calmada («Vamos para allá»). Las frases
 * fijas son grabaciones de Hera ([HeraClips], `res/raw/hera_*`); solo si falta alguna habla `TextToSpeech` en el idioma
 * de la interfaz: en español con la voz femenina de Google (es-es-x-eea / eec); en otro idioma, la que elija el motor
 * para ese idioma. A tono y ritmo tranquilos. Vive lo que la app (singleton): sigue
 * hablando aunque Buscar se cierre al saltar al planificador.
 */
@Singleton
class VoiceReply @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clips: HeraClips,
) {

    private var tts: TextToSpeech? = null
    private var ready = false
    /** Idioma con el que se preparó el motor: si la interfaz cambia de idioma, se vuelve a preparar. */
    private var ttsLang: Lang? = null
    private var pending: String? = null

    /** Contesta a una orden de voz: grabación de Hera si la hay; si no, el TTS con el texto equivalente. */
    fun reply(command: VoiceCommand, saved: Boolean = true) {
        val clipNames = when {
            command is VoiceCommand.Search -> listOf("hera_busco_1", "hera_busco_2", "hera_busco_3")
            !saved -> listOf("hera_no_guardado")
            command == VoiceCommand.Home -> listOf("hera_casa_1", "hera_casa_2", "hera_casa_3")
            else -> listOf("hera_trabajo_1", "hera_trabajo_2")
        }.shuffled()
        if (!clips.play(*clipNames.toTypedArray())) say(replyFor(command, saved))
    }

    fun notHeard() {
        if (!clips.play("hera_no_oigo")) say(notHeardText())
    }

    fun say(text: String) {
        val engine = tts
        if (engine == null) {
            pending = text
            tts = TextToSpeech(context) { status -> onInit(status) }
            return
        }
        if (!ready) {
            pending = text
            return
        }
        if (ttsLang != Lang.current) applyLanguage(engine)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "voice-reply")
    }

    private fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            Log.i(TAG, "TTS no disponible ($status)")
            return
        }
        applyLanguage(engine)
        engine.setPitch(PITCH)
        engine.setSpeechRate(RATE)
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        ready = true
        pending?.let { engine.speak(it, TextToSpeech.QUEUE_FLUSH, null, "voice-reply") }
        pending = null
    }

    /** Español: es-ES con la voz femenina de siempre. Otro idioma: solo el idioma; la voz la elige el motor. */
    private fun applyLanguage(engine: TextToSpeech) {
        val lang = Lang.current
        ttsLang = lang
        if (lang == Lang.ES) {
            engine.language = SPANISH
            pickVoice(engine)?.let { engine.voice = it }
        } else {
            engine.language = lang.locale
        }
    }

    /** Voz femenina es-ES: primero las de Google conocidas, sin red; si no, cualquiera es-ES local que no sea masculina. */
    private fun pickVoice(engine: TextToSpeech): Voice? {
        val spanish = runCatching { engine.voices }.getOrNull().orEmpty()
            .filter { it.locale.language == "es" && it.locale.country == "ES" }
        Log.i(TAG, "voces es-ES: " + spanish.joinToString { it.name })
        val local = spanish.filter { !it.isNetworkConnectionRequired }
        return FEMALE_PREFERRED.firstNotNullOfOrNull { id -> local.firstOrNull { id in it.name } }
            ?: FEMALE_PREFERRED.firstNotNullOfOrNull { id -> spanish.firstOrNull { id in it.name } }
            ?: local.firstOrNull { it.features.any { f -> "female" in f.lowercase() } }
    }

    companion object {
        private const val TAG = "VoiceReply"
        private val SPANISH = Locale("es", "ES")
        private val FEMALE_PREFERRED = listOf("es-es-x-eea", "es-es-x-eec")
        private const val PITCH = 1.0f
        private const val RATE = 0.95f

        // Solo para el TTS de reserva (cuando falta la grabación de Hera); en cada idioma, al usarse.
        private val HOME: List<String>
            get() = when (Lang.current) {
                Lang.ES -> listOf("¡Venga, vamos para casa!", "¡Te llevo a casa en un momentito!", "¡A casa! Vamos para allá.")
                Lang.EN -> listOf("Okay, let's head home!", "I'll get you home in no time!", "Home it is! Let's go.")
                Lang.PT -> listOf("Bora, vamos para casa!", "Levo você para casa rapidinho!", "Para casa! Vamos lá.")
                Lang.PT_PT -> listOf("Vamos lá para casa!", "Levo-te a casa num instante!", "Para casa! Vamos lá.")
            }
        private val WORK: List<String>
            get() = when (Lang.current) {
                Lang.ES -> listOf("¡Vamos al trabajo, mucho ánimo!", "¡Venga, que te llevo al curro!", "¡Al trabajo! Vamos para allá.")
                Lang.EN -> listOf("Off to work, you've got this!", "Okay, I'll get you to work!", "Work it is! Let's go.")
                Lang.PT -> listOf("Vamos para o trabalho, força!", "Bora, levo você para o trabalho!", "Para o trabalho! Vamos lá.")
                Lang.PT_PT -> listOf("Vamos para o trabalho, força!", "Vamos lá, levo-te ao trabalho!", "Para o trabalho! Vamos lá.")
            }
        private val SEARCH: List<String>
            get() = when (Lang.current) {
                Lang.ES -> listOf("¡Marchando! Te busco %s.", "¡Vale! Mira lo que he encontrado de %s.", "¡Hecho! Aquí tienes %s.")
                Lang.EN -> listOf("Coming right up! Looking for %s.", "Okay! Here's what I found for %s.", "Done! Here's %s.")
                Lang.PT -> listOf("É pra já! Vou buscar %s.", "Certo! Veja o que encontrei de %s.", "Pronto! Aqui está %s.")
                Lang.PT_PT -> listOf("É para já! Vou procurar %s.", "Certo! Vê o que encontrei de %s.", "Pronto! Aqui tens %s.")
            }
        private val NOT_SAVED: String
            get() = tr(
                es = "Uy, todavía no me has dicho dónde está. Guárdalo y te llevo cuando quieras.",
                en = "Oops, you haven't told me where that is yet. Save it and I'll take you whenever you like.",
                pt = "Ops, você ainda não me disse onde fica. Salve e eu levo você quando quiser.",
                ptPt = "Ups, ainda não me disseste onde fica. Guarda-o e levo-te quando quiseres.",
            )

        /** «No te he oído» del TTS de reserva, en el idioma de la interfaz. */
        fun notHeardText(): String = tr(
            es = "Perdona, no te he oído bien. ¿Me lo repites?",
            en = "Sorry, I didn't catch that. Could you say it again?",
            pt = "Desculpe, não ouvi direito. Pode repetir?",
            ptPt = "Desculpa, não te ouvi bem. Podes repetir?",
        )

        fun replyFor(command: VoiceCommand, saved: Boolean = true): String = when (command) {
            VoiceCommand.Home -> if (saved) HOME.random() else NOT_SAVED
            VoiceCommand.Work -> if (saved) WORK.random() else NOT_SAVED
            is VoiceCommand.Search -> SEARCH.random().format(command.query.ifBlank { tr(es = "eso", en = "that", pt = "isso") })
        }
    }
}
