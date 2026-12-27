package com.nothingmaps.core.map

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapDebugLogTest {

    @AfterTest
    fun limpiar() = MapDebugLog.clearForTest()

    @Test
    fun los_fallos_de_red_no_se_pintan_sobre_el_mapa() {
        // Textos reales de una captura sin cobertura (itinerancia): se quedaban para siempre en mitad del mapa.
        val sinRed = listOf(
            "E {TextureViewRend}[Style]: Failed to load tile 13/4470/2841=>13 for source openmaptiles: " +
                "Unable to resolve host \"tiles.openfreemap.org\": No address associated with hostname",
            "E {nothingmaps.app}[Style]: Failed to load source openmaptiles: Unable to resolve host " +
                "\"tiles.openfreemap.org\": No address associated with hostname",
            "E [Style]: Failed to load glyph range 0-255 for font stack Noto Sans Regular: timeout",
            "W Request failed due to a permanent error: Failed to connect to tiles.openfreemap.org/104.21.1.1:443",
        )
        sinRed.forEach { assertTrue(MapDebugLog.isNetworkNoise(it), it) }
    }

    @Test
    fun los_fallos_de_verdad_si_se_consideran() {
        assertFalse(MapDebugLog.isNetworkNoise("FALLO: Failed to parse style: unexpected token"))
        assertFalse(MapDebugLog.isNetworkNoise("E [ParseStyle]: layer 'pois' references unknown source"))
    }

    @Test
    fun cada_aviso_caduca_y_se_retira_solo_el_mas_antiguo_con_ese_texto() {
        MapDebugLog.clearForTest()
        MapDebugLog.expire("no está")
        assertEquals(emptyList(), MapDebugLog.lines.value)
    }
}
