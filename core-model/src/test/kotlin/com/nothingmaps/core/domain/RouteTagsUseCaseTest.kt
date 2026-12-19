package com.nothingmaps.core.domain

import com.nothingmaps.core.model.EdgeUse
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteAttributes
import com.nothingmaps.core.model.RouteSegmentInfo
import com.nothingmaps.core.model.RouteTagKind
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteTagsUseCaseTest {
    private val useCase = RouteTagsUseCase()

    private fun route(attributes: RouteAttributes?) = Route(
        id = "r1",
        mode = TravelMode.PIE,
        origin = Waypoint(LatLng(37.0057, -1.8908), "Olmar"),
        destination = Waypoint(LatLng(37.2436, -1.8591), "Nira"),
        geometry = listOf(LatLng(37.0057, -1.8908), LatLng(37.2436, -1.8591)),
        lengthM = 1_000.0,
        durationS = 600.0,
        legs = emptyList(),
        maneuvers = emptyList(),
        attributes = attributes,
    )

    @Test
    fun sin_atributos_no_hay_tags() {
        assertEquals(emptyList(), useCase(route(null)))
    }

    @Test
    fun sendero_con_distancia_escaleras_sin_distancia() {
        val attributes = RouteAttributes(
            listOf(
                RouteSegmentInfo(0.0, 490.0, EdgeUse.SENDERO, paved = false, cobblestone = false, speedLimitKmh = null),
                RouteSegmentInfo(490.0, 510.0, EdgeUse.ESCALERAS, paved = null, cobblestone = false, speedLimitKmh = null),
            ),
        )
        val tags = useCase(route(attributes))
        val sendero = tags.first { it.kind == RouteTagKind.SENDERO }
        assertEquals(490.0, sendero.distanceM)
        val escaleras = tags.first { it.kind == RouteTagKind.ESCALERAS }
        assertNull(escaleras.distanceM)
    }

    @Test
    fun empedrado_carril_bici_y_sin_asfaltar() {
        val attributes = RouteAttributes(
            listOf(
                RouteSegmentInfo(0.0, 100.0, EdgeUse.ACERA, paved = true, cobblestone = true, speedLimitKmh = null),
                RouteSegmentInfo(100.0, 300.0, EdgeUse.CARRIL_BICI, paved = true, cobblestone = false, speedLimitKmh = 30),
                RouteSegmentInfo(300.0, 350.0, EdgeUse.PISTA, paved = false, cobblestone = false, speedLimitKmh = null),
            ),
        )
        val tags = useCase(route(attributes))
        assertEquals(100.0, tags.first { it.kind == RouteTagKind.EMPEDRADO }.distanceM)
        assertEquals(200.0, tags.first { it.kind == RouteTagKind.CARRIL_BICI }.distanceM)
        assertEquals(50.0, tags.first { it.kind == RouteTagKind.SENDERO }.distanceM)   // PISTA cuenta como SENDERO
        assertEquals(50.0, tags.first { it.kind == RouteTagKind.SIN_ASFALTAR }.distanceM)
        assertTrue(tags.none { it.kind == RouteTagKind.ESCALERAS })
    }
}
