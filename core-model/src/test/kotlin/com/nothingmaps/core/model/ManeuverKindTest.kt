package com.nothingmaps.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ManeuverKindTest {
    @Test
    fun hay_exactamente_ocho_maniobras_como_en_iconos_dot() {
        assertEquals(8, ManeuverKind.entries.size)
    }

    @Test
    fun los_tres_modos_en_el_orden_de_las_pestanas() {
        assertEquals(listOf(TravelMode.COCHE, TravelMode.PIE, TravelMode.BICI), TravelMode.entries.toList())
    }
}
