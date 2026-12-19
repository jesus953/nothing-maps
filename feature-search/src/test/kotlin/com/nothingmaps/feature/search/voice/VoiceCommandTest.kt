package com.nothingmaps.feature.search.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandTest {

    @Test
    fun casaYTrabajo() {
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Llévame a casa"))
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("llevame a mi casa"))
        assertEquals(VoiceCommand.Home, VoiceCommand.parse("Casa"))
        assertEquals(VoiceCommand.Work, VoiceCommand.parse("navega al trabajo"))
        assertEquals(VoiceCommand.Work, VoiceCommand.parse("Ir a mi trabajo."))
    }

    @Test
    fun busquedaLimpia() {
        assertEquals(VoiceCommand.Search("Gasolinera"), VoiceCommand.parse("Gasolinera más cercana"))
        assertEquals(VoiceCommand.Search("farmacia"), VoiceCommand.parse("farmacia abierta"))
        assertEquals(VoiceCommand.Search("Suimasa"), VoiceCommand.parse("llévame a la Suimasa"))
        assertEquals(VoiceCommand.Search("Ayuntamiento de Purchena"), VoiceCommand.parse("cómo llegar al Ayuntamiento de Purchena"))
        assertEquals(VoiceCommand.Search("gasolinera suimasa"), VoiceCommand.parse("gasolinera suimasa"))
    }

    @Test
    fun noSeComeNombresQueEmpiezanComoUnaOrden() {
        assertEquals(VoiceCommand.Search("Irati"), VoiceCommand.parse("Irati"))
        assertEquals(VoiceCommand.Search("Casablanca"), VoiceCommand.parse("Casablanca"))
    }
}
