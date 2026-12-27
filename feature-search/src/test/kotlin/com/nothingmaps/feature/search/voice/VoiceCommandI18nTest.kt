package com.nothingmaps.feature.search.voice

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.SearchCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Órdenes de voz en inglés y portugués (el español sigue en [VoiceCommandTest], con la JVM en español). */
class VoiceCommandI18nTest {

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun ingles_casa_y_trabajo() = inLang(Lang.EN) {
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Take me home"))
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("navigate to my house"))
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Home."))
        assertEquals(VoiceCommand.Work, VoiceCommand.parse("take me to work"))
        assertEquals(VoiceCommand.Work, VoiceCommand.parse("Directions to the office"))
        // El español sigue valiendo con la interfaz en inglés.
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Llévame a casa"))
    }

    @Test
    fun ingles_busqueda_limpia_y_categoria() = inLang(Lang.EN) {
        assertEquals(VoiceCommand.Search("gas station"), VoiceCommand.parse("Take me to the nearest gas station"))
        assertEquals(VoiceCommand.Search("gas station"), VoiceCommand.parse("gas station near me"))
        assertEquals(VoiceCommand.Search("gas station"), VoiceCommand.parse("Nearest gas station"))
        assertEquals(VoiceCommand.Search("Pharmacy"), VoiceCommand.parse("Pharmacy open now"))
        assertEquals(VoiceCommand.Search("Plaza Mayor"), VoiceCommand.parse("navigate to Plaza Mayor"))
        assertEquals(SearchCategory.GASOLINA, VoiceCommand.categoryOf("gas station"))
        assertEquals(SearchCategory.GASOLINA, VoiceCommand.categoryOf("Petrol station"))
        assertEquals(SearchCategory.FARMACIAS, VoiceCommand.categoryOf("pharmacy"))
        assertEquals(SearchCategory.SUPER, VoiceCommand.categoryOf("supermarket"))
        assertEquals(SearchCategory.GASOLINA, VoiceCommand.categoryOf("gasolinera"))
        assertNull(VoiceCommand.categoryOf("Gasolinera Suimasa"))
    }

    @Test
    fun portugues_casa_trabalho_e_busca() = inLang(Lang.PT) {
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Me leve para casa"))
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("leve-me para casa"))
        assertEquals(VoiceCommand.Work, VoiceCommand.parse("ir para o trabalho"))
        assertEquals(VoiceCommand.Search("Posto de gasolina"), VoiceCommand.parse("Posto de gasolina mais próximo"))
        assertEquals(VoiceCommand.Search("farmácia"), VoiceCommand.parse("farmácia perto de mim"))
        assertEquals(VoiceCommand.Search("Farmácia"), VoiceCommand.parse("Farmácia aberta"))
        assertEquals(VoiceCommand.Search("Praça da Sé"), VoiceCommand.parse("me leva para a Praça da Sé"))
        assertEquals(SearchCategory.GASOLINA, VoiceCommand.categoryOf("posto de gasolina"))
        assertEquals(SearchCategory.FARMACIAS, VoiceCommand.categoryOf("Farmácia"))
        assertEquals(SearchCategory.SUPER, VoiceCommand.categoryOf("mercado"))
    }

    @Test
    fun portugues_de_portugal() = inLang(Lang.PT_PT) {
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Leva-me a casa"))
        assertEquals(VoiceCommand.Search("Bomba de gasolina"), VoiceCommand.parse("Bomba de gasolina mais próxima"))
        assertEquals(SearchCategory.GASOLINA, VoiceCommand.categoryOf("Bomba de gasolina"))
    }

    @Test
    fun en_espanol_no_cambia_nada() = inLang(Lang.ES) {
        // Las palabras de otros idiomas no se aplican con la interfaz en español.
        assertEquals(VoiceCommand.Search("take me home"), VoiceCommand.parse("take me home"))
        assertNull(VoiceCommand.categoryOf("gas station"))
        assertNull(VoiceCommand.categoryOf("mercado"))
        assertEquals(VoiceCommand.Search("A Coruña"), VoiceCommand.parse("A Coruña"))
    }
}
