package com.nothingmaps.core.map.overlay

import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RouteFeaturesTest {
    // ~1112 m al norte: suficiente para partirla en un `traveledM` intermedio.
    private val straightLine = listOf(LatLng(37.0000, -1.0000), LatLng(37.0100, -1.0000))

    @Test
    fun principalSinRecorridoEsUnaSolaLineaMain() {
        val route = RouteDisplay(id = "r1", mode = TravelMode.COCHE, geometry = straightLine, role = RouteRole.PRINCIPAL)
        val lines = RouteFeatures.build(listOf(route)).features().orEmpty().filter { it.geometry() is LineString }
        assertEquals(1, lines.size)
        assertEquals("main", lines[0].getStringProperty("role"))
        assertEquals("coche", lines[0].getStringProperty("mode"))
        assertEquals("r1", lines[0].getStringProperty("id"))
    }

    @Test
    fun alternativaProduceRoleAlt() {
        val route = RouteDisplay(id = "r2", mode = TravelMode.PIE, geometry = straightLine, role = RouteRole.ALTERNATIVA)
        val lines = RouteFeatures.build(listOf(route)).features().orEmpty().filter { it.geometry() is LineString }
        assertEquals(1, lines.size)
        assertEquals("alt", lines[0].getStringProperty("role"))
        assertEquals("pie", lines[0].getStringProperty("mode"))
    }

    @Test
    fun principalConRecorridoSeCortaEnTraveledYMain() {
        val route = RouteDisplay(
            id = "r3",
            mode = TravelMode.BICI,
            geometry = straightLine,
            role = RouteRole.PRINCIPAL,
            traveledM = 500.0,
        )
        val lines = RouteFeatures.build(listOf(route)).features().orEmpty().filter { it.geometry() is LineString }
        assertEquals(setOf("traveled", "main"), lines.map { it.getStringProperty("role") }.toSet())
        lines.forEach { assertEquals("bici", it.getStringProperty("mode")) }
    }

    @Test
    fun burbujaGeneraUnPuntoConImagenYTexto() {
        val route = RouteDisplay(
            id = "r4",
            mode = TravelMode.COCHE,
            geometry = straightLine,
            role = RouteRole.PRINCIPAL,
            bubble = "3 min",
        )
        val bubble = RouteFeatures.build(listOf(route)).features().orEmpty().first { it.geometry() is Point }
        assertEquals("bubble", bubble.getStringProperty("kind"))
        assertEquals(RouteFeatures.bubbleImageId("r4"), bubble.getStringProperty("image"))
        assertEquals("3 min", bubble.getStringProperty("text"))
        assertNotNull(bubble.getStringProperty("anchor"))
    }

    @Test
    fun sinBurbujaNoHayPunto() {
        val route = RouteDisplay(id = "r5", mode = TravelMode.COCHE, geometry = straightLine, role = RouteRole.PRINCIPAL)
        val features = RouteFeatures.build(listOf(route)).features().orEmpty()
        assertTrue(features.none { it.geometry() is Point })
    }
    @Test
    fun tramoDeTransportePintaSuColorYSusDosParadas() {
        val route = RouteDisplay(
            id = "t0",
            mode = TravelMode.COCHE,
            geometry = straightLine,
            role = RouteRole.PRINCIPAL,
            bubble = "no se usa",
            lineColorArgb = 0xFF9D6830.toInt(),
        )
        val features = RouteFeatures.build(listOf(route)).features().orEmpty()
        val line = features.single { it.geometry() is LineString }
        assertEquals(RouteFeatures.TRANSIT_MODE, line.getStringProperty("mode"))
        assertEquals("main", line.getStringProperty("role"))
        assertEquals("#9D6830", line.getStringProperty("color"))
        val stops = features.filter { it.geometry() is Point }
        assertEquals(listOf("parada", "parada"), stops.map { it.getStringProperty("kind") })
        assertEquals(straightLine.first().lat, (stops[0].geometry() as Point).latitude(), 1e-9)
        assertEquals(straightLine.last().lat, (stops[1].geometry() as Point).latitude(), 1e-9)
    }
}
