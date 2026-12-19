package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class CarEtaCorrectionTest {

    private fun maneuver(distanceM: Double, durationS: Double) = Maneuver(
        kind = ManeuverKind.RECTO,
        instruction = "",
        streetName = null,
        distanceM = distanceM,
        durationS = durationS,
        point = LatLng(0.0, 0.0),
        offsetM = 0.0,
        shapeIndex = 0,
        bearingBefore = null,
        bearingAfter = null,
    )

    private fun route(mode: TravelMode, vararg maneuvers: Maneuver): Route {
        val length = maneuvers.sumOf { it.distanceM }
        val duration = maneuvers.sumOf { it.durationS }
        val wp = Waypoint(position = LatLng(0.0, 0.0), name = "")
        return Route(
            id = "r", mode = mode, origin = wp, destination = wp, geometry = emptyList(),
            lengthM = length, durationS = duration,
            legs = listOf(Leg(length, duration, maneuvers.indices)),
            maneuvers = maneuvers.toList(),
        )
    }

    @Test
    fun purchena_olmar_tramos_lentos_de_valhalla_a_45() {
        // Las cifras de Valhalla del 8-oct: autovía 28,7 km en 15,7 min; AL-6111 5,2 km en 12 min; Cabrera 5,4 km en 12,5 min.
        val r = route(
            TravelMode.COCHE,
            maneuver(28_700.0, 15.7 * 60),
            maneuver(5_200.0, 12.0 * 60),
            maneuver(5_400.0, 12.5 * 60),
        )
        val fixed = CarEtaCorrection.apply(r)
        assertEquals(15.7 * 60, fixed.maneuvers[0].durationS, 0.01) // la autovía no se toca
        assertEquals(5_200.0 / (45 / 3.6), fixed.maneuvers[1].durationS, 0.01)
        assertEquals(5_400.0 / (45 / 3.6), fixed.maneuvers[2].durationS, 0.01)
        assertEquals(fixed.maneuvers.sumOf { it.durationS }, fixed.durationS, 0.01)
        assertEquals(fixed.durationS, fixed.legs.single().durationS, 0.01)
    }

    @Test
    fun tramos_cortos_y_rapidos_y_otros_modos_igual() {
        val corto = route(TravelMode.COCHE, maneuver(800.0, 120.0)) // calle a 24 km/h: es una calle, se respeta
        assertSame(corto, CarEtaCorrection.apply(corto))
        val bici = route(TravelMode.BICI, maneuver(5_000.0, 1_200.0))
        assertSame(bici, CarEtaCorrection.apply(bici))
    }
}
