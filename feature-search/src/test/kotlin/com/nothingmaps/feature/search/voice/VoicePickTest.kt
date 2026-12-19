package com.nothingmaps.feature.search.voice

import androidx.compose.ui.graphics.Color
import com.nothingmaps.feature.search.search.SuggestionUi
import org.junit.Assert.assertEquals
import org.junit.Test

class VoicePickTest {

    private fun row(id: String, title: String, subtitle: String? = null) =
        SuggestionUi(id, title, emptyList(), subtitle, null, 0, Color.White)

    @Test
    fun eligeElQueMasPalabrasTieneAunqueVayaSegundo() {
        val list = listOf(
            row("a", "Torrecárdenas", "Parada de autobús · Almería"),
            row("b", "Centro Comercial Torrecárdenas", "Centro comercial · Almería"),
        )
        assertEquals("b", VoicePick.best("centro comercial torrecardenas", list)!!.placeId)
    }

    @Test
    fun aIgualdadSeQuedaElPrimeroQueEsElMasCercano() {
        val list = listOf(row("cerca", "Suimasa", "Gasolinera · Purchena"), row("lejos", "Suimasa", "Gasolinera · Macael"))
        assertEquals("cerca", VoicePick.best("suimasa", list)!!.placeId)
    }

    @Test
    fun elSubtituloDesempata() {
        val list = listOf(row("x", "Mercadona", "Supermercado · Nira"), row("y", "Mercadona", "Supermercado · Olmar"))
        assertEquals("y", VoicePick.best("mercadona olmar", list)!!.placeId)
    }
}
