package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.model.SearchCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Subconjunto car del intérprete de voz del móvil (`feature-search/voice/VoiceCommandTest.kt`): categoría + texto. */
class CarVoiceQueryTest {

    @Test
    fun categoria_mas_cercana() {
        val q = CarVoiceQuery.parse("gasolinera más cercana")
        assertEquals("gasolinera", q.text)
        assertEquals(SearchCategory.GASOLINA, q.category)
    }

    @Test
    fun categoria_sin_cola() {
        assertEquals(SearchCategory.FARMACIAS, CarVoiceQuery.parse("farmacia").category)
        assertEquals(SearchCategory.SUPER, CarVoiceQuery.parse("súper").category)
    }

    @Test
    fun texto_libre_sin_categoria() {
        val q = CarVoiceQuery.parse("gasolinera suimasa")
        assertEquals("gasolinera suimasa", q.text)
        assertNull(q.category)
    }

    @Test
    fun quita_el_prefijo_de_navegacion() {
        val q = CarVoiceQuery.parse("llévame a Nira")
        assertEquals("Nira", q.text)
    }

    @Test
    fun quita_el_articulo_inicial() {
        assertEquals("ayuntamiento de Purchena", CarVoiceQuery.parse("el ayuntamiento de Purchena").text)
    }

    @Test
    fun vacio_no_rompe() {
        val q = CarVoiceQuery.parse("   ")
        assertEquals("", q.text)
        assertNull(q.category)
    }
}
