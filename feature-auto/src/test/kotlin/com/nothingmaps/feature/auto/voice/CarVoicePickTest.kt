package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun row(title: String, category: String? = null, locality: String? = null, distanceM: Double? = null) =
    CarVoiceResultRow("id-$title", title, category, locality, LatLng(0.0, 0.0), distanceM)

/** Duplica `feature-search/voice/VoicePickTest.kt` sobre [CarVoiceResultRow] (boceto F10-D). */
class CarVoicePickTest {

    @Test
    fun el_nombre_con_mas_palabras_dichas_gana() {
        val rows = listOf(
            row("Suimasa", category = "Gasolinera", locality = "Macael", distanceM = 5_800.0),
            row("Est. de servicio Suimasa", category = "Gasolinera", locality = "Fines", distanceM = 7_000.0),
            row("SUIMASA", category = "Gasolinera", locality = "Purchena", distanceM = 2_400.0),
        )
        // Las tres tienen «suimasa»; a igualdad de nombre gana la más cercana (índice 2: 2,4 km).
        assertEquals(2, CarVoicePick.bestIndex("gasolinera suimasa", rows))
    }

    @Test
    fun centro_comercial_torrecardenas_antes_que_una_parada_suelta() {
        val rows = listOf(
            row("Torrecárdenas"),
            row("Centro Comercial Torrecárdenas"),
        )
        assertEquals(1, CarVoicePick.bestIndex("centro comercial torrecardenas", rows))
    }

    @Test
    fun por_categoria_la_mas_cercana_aunque_otra_lleve_la_palabra_en_el_nombre() {
        val rows = listOf(
            row("Gasolinera Repsol", category = "Gasolinera", locality = "Olmar", distanceM = 2_900.0),
            row("Suimasa", category = "Gasolinera", locality = "Olmar", distanceM = 900.0),
        )
        assertEquals(0, CarVoicePick.bestIndex("gasolinera", rows))
        assertEquals(1, CarVoicePick.bestIndex("gasolinera", rows, byDistance = true))
    }

    @Test
    fun sin_resultados_no_hay_mejor() {
        assertNull(CarVoicePick.bestIndex("gasolinera", emptyList()))
    }

    @Test
    fun sin_palabras_utiles_en_lo_dicho_la_primera_de_la_lista() {
        assertEquals(0, CarVoicePick.bestIndex("de la el", listOf(row("A"), row("B"))))
    }

    @Test
    fun sin_coincidencias_gana_igualmente_la_mas_cercana() {
        val rows = listOf(row("Lejos", distanceM = 9_000.0), row("Cerca", distanceM = 100.0))
        assertEquals(1, CarVoicePick.bestIndex("otra cosa distinta", rows))
    }
}
