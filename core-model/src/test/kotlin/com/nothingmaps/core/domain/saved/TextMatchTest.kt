package com.nothingmaps.core.domain.saved

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextMatchTest {

    @Test
    fun normalize_quita_tildes_y_pasa_a_minusculas() {
        assertEquals("cafe", TextMatch.normalize("Café"))
        assertEquals("plaza mayor", TextMatch.normalize("PLAZA mayor"))
        assertEquals("nino", TextMatch.normalize("Niño"))
    }

    @Test
    fun matches_sin_tildes_ni_mayusculas() {
        assertTrue(TextMatch.matches("Café Plaza", "cafe"))
        assertTrue(TextMatch.matches("Café Plaza", "CAFE"))
        assertTrue(TextMatch.matches("café Plaza", "café"))
    }

    @Test
    fun matches_por_palabras() {
        assertTrue(TextMatch.matches("Plaza Mayor", "mayor"))
        assertTrue(TextMatch.matches("Plaza Mayor", "plaz"))
        assertFalse(TextMatch.matches("Plaza Mayor", "ayor"))
    }

    @Test
    fun query_en_blanco_coincide_con_todo() {
        assertTrue(TextMatch.matches("Cualquier cosa", ""))
        assertTrue(TextMatch.matches("Cualquier cosa", "   "))
    }

    @Test
    fun sin_coincidencia() {
        assertFalse(TextMatch.matches("Café Plaza", "playa"))
    }
}
