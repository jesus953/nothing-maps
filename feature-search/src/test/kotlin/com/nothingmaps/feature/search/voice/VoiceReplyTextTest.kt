package com.nothingmaps.feature.search.voice

import com.nothingmaps.core.i18n.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Textos del TTS de reserva (solo cuando falta la grabación de Hera), en cada idioma. */
class VoiceReplyTextTest {

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun espanol_como_siempre() = inLang(Lang.ES) {
        assertEquals("Perdona, no te he oído bien. ¿Me lo repites?", VoiceReply.notHeardText())
        val home = VoiceReply.replyFor(VoiceCommand.Home)
        assertTrue(home, home.contains("casa"))
        assertTrue(VoiceReply.replyFor(VoiceCommand.Search("farmacia")).contains("farmacia"))
    }

    @Test
    fun ingles_y_portugues() {
        inLang(Lang.EN) {
            assertEquals("Sorry, I didn't catch that. Could you say it again?", VoiceReply.notHeardText())
            assertTrue(VoiceReply.replyFor(VoiceCommand.Home).contains("home", ignoreCase = true))
            assertTrue(VoiceReply.replyFor(VoiceCommand.Work, saved = false).startsWith("Oops"))
            assertTrue(VoiceReply.replyFor(VoiceCommand.Search("")).contains("that"))
        }
        inLang(Lang.PT) {
            assertTrue(VoiceReply.replyFor(VoiceCommand.Home).contains("casa"))
            assertTrue(VoiceReply.replyFor(VoiceCommand.Search("farmácia")).contains("farmácia"))
        }
        inLang(Lang.PT_PT) {
            assertEquals("Desculpa, não te ouvi bem. Podes repetir?", VoiceReply.notHeardText())
        }
    }
}
