package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlin.test.Test
import kotlin.test.assertTrue

class ShareDirectionsUseCaseTest {
    private val useCase = ShareDirectionsUseCase(FormatUseCase())

    private fun maneuver(kind: ManeuverKind, instruction: String, distanceM: Double) = Maneuver(
        kind = kind,
        instruction = instruction,
        streetName = null,
        distanceM = distanceM,
        durationS = distanceM / 1.3,
        point = LatLng(37.0, -1.9),
        offsetM = 0.0,
        shapeIndex = 0,
        bearingBefore = null,
        bearingAfter = null,
    )

    @Test
    fun incluye_titulo_pasos_y_enlace_geo() {
        val destination = LatLng(37.2436, -1.8591)
        val route = Route(
            id = "r1",
            mode = TravelMode.PIE,
            origin = Waypoint(LatLng(37.0057, -1.8908), "Olmar"),
            destination = Waypoint(destination, "Castillo del Cerro"),
            geometry = listOf(LatLng(37.0057, -1.8908), destination),
            lengthM = 1_480.0,
            durationS = 1_200.0,
            legs = emptyList(),
            maneuvers = listOf(
                maneuver(ManeuverKind.RECTO, "Sal por Calle Mayor", 400.0),
                maneuver(ManeuverKind.LLEGADA, "Has llegado", 0.0),
            ),
        )
        val text = useCase(route, "Castillo del Cerro")

        assertTrue(text.startsWith("Castillo del Cerro\n"))
        assertTrue(text.contains("1,5 km"))
        assertTrue(text.contains("1. Sal por Calle Mayor"))
        assertTrue(text.contains("400 m"))
        assertTrue(text.contains("2. Has llegado"))
        assertTrue(text.contains("geo:37.2436,-1.8591"))
    }
}
