package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RadarVoiceCue
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.SpeedCamera
import com.nothingmaps.core.model.SpeedCameraKind
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedCameraAlertsTest {

    // Ruta recta hacia el norte de ≈ 11 km por el meridiano -1,9.
    private val lon = -1.9
    private fun at(m: Double, eastM: Double = 0.0) =
        LatLng(37.0 + m / 111_320.0, lon + eastM / (111_320.0 * kotlin.math.cos(Math.toRadians(37.0))))

    private val route = Route(
        id = "r", mode = TravelMode.COCHE,
        origin = Waypoint(at(0.0), "A"), destination = Waypoint(at(11_000.0), "B"),
        geometry = (0..110).map { at(it * 100.0) },
        lengthM = 11_000.0, durationS = 600.0, legs = emptyList(), maneuvers = emptyList(),
    )

    private val cameras = listOf(
        SpeedCamera(at(2_000.0, 8.0), SpeedCameraKind.FIJO, limitKmh = 80),           // DGT
        SpeedCamera(at(2_060.0, -6.0), SpeedCameraKind.FIJO),                          // mismo radar en OSM, desplazado
        SpeedCamera(at(2_030.0, 25.0), SpeedCameraKind.FIJO, bearingDeg = 0),          // otra calzada, mismo sentido
        SpeedCamera(at(5_000.0, 45.0), SpeedCameraKind.FIJO, limitKmh = 50),           // fuera de la ruta
        SpeedCamera(at(6_000.0), SpeedCameraKind.FIJO, limitKmh = 100, bearingDeg = 180), // sentido contrario
        SpeedCamera(at(7_000.0), SpeedCameraKind.TRAMO, limitKmh = 80, end = at(9_000.0)),
    )

    @Test
    fun soloUnRadarPorPuntoYNadaFueraDeRutaNiEnSentidoContrario() {
        val alerts = SpeedCameraAlerts(route, cameras)
        assertEquals(1, alerts.points.size)
        assertEquals(80, alerts.points.single().limitKmh)
        assertEquals(1, alerts.sections.size)
    }

    @Test
    fun avisaSegunVelocidadUnaSolaVezYLuegoLevantaElPie() {
        val alerts = SpeedCameraAlerts(route, cameras)
        assertNull(alerts.update(1_000.0, 100, 0).alert)                                     // a 1 km: aún no

        val first = alerts.update(1_300.0, 100, 1_000)                                       // a 700 m y a 100 km/h
        assertEquals(SpeedCameraKind.FIJO, first.alert!!.kind)
        assertTrue(first.alert!!.overLimit)
        assertEquals(listOf(RadarVoiceCue.Approaching(SpeedCameraKind.FIJO, 800, 80)), first.cues)

        assertTrue(alerts.update(1_500.0, 100, 2_000).cues.isEmpty())                       // ya avisado
        assertEquals(listOf(RadarVoiceCue.OverLimit), alerts.update(1_900.0, 100, 3_000).cues)
        assertTrue(alerts.update(1_950.0, 100, 4_000).cues.isEmpty())                       // «levanta el pie» una vez
        assertNull(alerts.update(2_100.0, 100, 5_000).alert)                                // pasado
    }

    @Test
    fun aMenosVelocidadAvisaMasCerca() {
        val alerts = SpeedCameraAlerts(route, cameras)
        assertNull(alerts.update(1_600.0, 40, 0).alert)                                     // a 400 m y 40 km/h: aún no
        val near = alerts.update(1_750.0, 40, 1_000)
        assertEquals(listOf(RadarVoiceCue.Approaching(SpeedCameraKind.FIJO, 300, 80)), near.cues)
    }

    @Test
    fun tramoConVelocidadMedia() {
        val alerts = SpeedCameraAlerts(route, cameras)
        val approaching = alerts.update(6_600.0, 90, 0)
        assertEquals(SpeedCameraKind.TRAMO, approaching.alert!!.kind)
        assertTrue(approaching.cues.isEmpty())                                                // se anuncia al entrar

        val start = alerts.update(7_010.0, 90, 10_000)
        assertEquals(listOf(RadarVoiceCue.SectionStart(80)), start.cues)
        assertTrue(start.alert!!.inSection)

        val mid = alerts.update(8_010.0, 90, 50_000)                                         // 1 km en 40 s = 90 km/h
        assertEquals(90, mid.alert!!.sectionAverageKmh)
        assertTrue(mid.alert!!.overLimit)
        assertEquals(990.0, mid.alert!!.distanceM, 1.0)

        assertEquals(listOf(RadarVoiceCue.SectionEnd), alerts.update(9_050.0, 90, 90_000).cues)
    }
}
