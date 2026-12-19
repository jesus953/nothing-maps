package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ManeuverKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ValhallaManeuverMapTest {

    @Test
    fun mapeo_d_10() {
        listOf(9, 18, 20, 23).forEach { assertEquals(ManeuverKind.LEVE_DERECHA, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(10, 11).forEach { assertEquals(ManeuverKind.DERECHA, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(12, 13).forEach { assertEquals(ManeuverKind.CAMBIO_SENTIDO, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(14, 15).forEach { assertEquals(ManeuverKind.IZQUIERDA, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(16, 19, 21, 24).forEach { assertEquals(ManeuverKind.LEVE_IZQUIERDA, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(26, 27).forEach { assertEquals(ManeuverKind.ROTONDA, ValhallaManeuverMap.kind(it), "type $it") }
        listOf(4, 5, 6).forEach { assertEquals(ManeuverKind.LLEGADA, ValhallaManeuverMap.kind(it), "type $it") }
    }

    @Test
    fun resto_de_tipos_cae_en_recto() {
        val resto = listOf(0, 1, 2, 3, 7, 8, 17, 22, 25, 28, 30, 31, 35, 39, 43)
        resto.forEach { assertEquals(ManeuverKind.RECTO, ValhallaManeuverMap.kind(it), "type $it") }
    }
}
