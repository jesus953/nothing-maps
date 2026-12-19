package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ManeuverMergerTest {

    private fun maneuver(kind: ManeuverKind, distanceM: Double, offsetM: Double = 0.0) = Maneuver(
        kind = kind,
        instruction = kind.name,
        streetName = null,
        distanceM = distanceM,
        durationS = distanceM / 10.0,
        point = LatLng(37.0, -1.9),
        offsetM = offsetM,
        shapeIndex = 0,
        bearingBefore = null,
        bearingAfter = null,
    )

    @Test
    fun fusiona_tramos_menores_de_25m_con_el_anterior() {
        val maneuvers = listOf(
            maneuver(ManeuverKind.DERECHA, distanceM = 10.0, offsetM = 0.0),   // tramo corto: se fusiona
            maneuver(ManeuverKind.IZQUIERDA, distanceM = 100.0, offsetM = 10.0),
            maneuver(ManeuverKind.RECTO, distanceM = 200.0, offsetM = 110.0),
        )
        val merged = ManeuverMerger.merge(maneuvers)
        assertEquals(2, merged.size)
        assertEquals(ManeuverKind.DERECHA, merged[0].kind)
        assertEquals(110.0, merged[0].distanceM)   // 10 + 100
        assertEquals(ManeuverKind.RECTO, merged[1].kind)
        assertEquals(200.0, merged[1].distanceM)
    }

    @Test
    fun no_fusiona_tramos_de_25m_o_mas() {
        val maneuvers = listOf(
            maneuver(ManeuverKind.DERECHA, distanceM = 25.0),
            maneuver(ManeuverKind.IZQUIERDA, distanceM = 100.0),
        )
        val merged = ManeuverMerger.merge(maneuvers)
        assertEquals(2, merged.size)
    }

    @Test
    fun la_llegada_nunca_se_fusiona() {
        val maneuvers = listOf(
            maneuver(ManeuverKind.RECTO, distanceM = 400.0),
            maneuver(ManeuverKind.DERECHA, distanceM = 5.0),   // tramo muy corto justo antes de llegar
            maneuver(ManeuverKind.LLEGADA, distanceM = 0.0),
        )
        val merged = ManeuverMerger.merge(maneuvers)
        assertEquals(3, merged.size)
        assertEquals(ManeuverKind.LLEGADA, merged.last().kind)
    }

    @Test
    fun cadena_de_fusiones_consecutivas() {
        val maneuvers = listOf(
            maneuver(ManeuverKind.DERECHA, distanceM = 5.0),
            maneuver(ManeuverKind.IZQUIERDA, distanceM = 10.0),
            maneuver(ManeuverKind.RECTO, distanceM = 300.0),
        )
        val merged = ManeuverMerger.merge(maneuvers)
        assertEquals(1, merged.size)
        assertEquals(ManeuverKind.DERECHA, merged[0].kind)
        assertEquals(315.0, merged[0].distanceM)
    }
}
