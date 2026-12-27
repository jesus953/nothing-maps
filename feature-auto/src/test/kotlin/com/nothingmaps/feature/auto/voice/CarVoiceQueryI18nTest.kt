package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.SearchCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Lo dicho en el coche en inglés y portugués (el español está en [CarVoiceQueryTest]). */
class CarVoiceQueryI18nTest {

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun ingles() = inLang(Lang.EN) {
        val q = CarVoiceQuery.parse("Navigate to the nearest gas station")
        assertEquals("gas station", q.text)
        assertEquals(SearchCategory.GASOLINA, q.category)
        assertEquals(SearchCategory.FARMACIAS, CarVoiceQuery.parse("pharmacy open now").category)
        assertEquals("Nira", CarVoiceQuery.parse("take me to Nira").text)
        assertEquals(SearchCategory.GASOLINA, CarVoiceQuery.parse("gasolinera más cercana").category)
    }

    @Test
    fun portugues() = inLang(Lang.PT) {
        val q = CarVoiceQuery.parse("posto de gasolina mais próximo")
        assertEquals("posto de gasolina", q.text)
        assertEquals(SearchCategory.GASOLINA, q.category)
        assertEquals("Nira", CarVoiceQuery.parse("leve-me para Nira").text)
        assertEquals(SearchCategory.SUPER, CarVoiceQuery.parse("mercado perto de mim").category)
    }

    @Test
    fun en_espanol_no_se_aplican_las_otras() = inLang(Lang.ES) {
        val q = CarVoiceQuery.parse("gas station near me")
        assertEquals("gas station near me", q.text)
        assertNull(q.category)
    }
}
