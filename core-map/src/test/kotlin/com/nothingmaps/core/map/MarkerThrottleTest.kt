package com.nothingmaps.core.map

import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkerThrottleTest {
    private val sol = LatLng(40.4169, -3.7035)
    private val mpp = 0.2 // metros por píxel, zoom alto
    private fun puck(pos: LatLng = sol, heading: Float? = 90f, acc: Float = 8f) =
        MapMarkers(puck = PuckMarker(position = pos, accuracyM = acc, headingDeg = heading))

    @Test
    fun el_temblor_de_la_brujula_no_reescribe_el_marcador() {
        assertFalse(leadVisiblyChanged(puck(heading = 90f), puck(heading = 90.6f), mpp))
        assertFalse(leadVisiblyChanged(puck(heading = 359.5f), puck(heading = 0.4f), mpp), "el paso por el norte no es un giro")
        assertTrue(leadVisiblyChanged(puck(heading = 90f), puck(heading = 92f), mpp))
        assertTrue(leadVisiblyChanged(puck(heading = 359f), puck(heading = 1f), mpp))
    }

    @Test
    fun menos_de_un_tercio_de_pixel_no_se_redibuja_y_mas_si() {
        val casi = LatLng(sol.lat + 0.03 / 111_320.0, sol.lon)      // 3 cm = 0,15 px
        val lejos = LatLng(sol.lat + 0.10 / 111_320.0, sol.lon)     // 10 cm = 0,5 px
        assertFalse(leadVisiblyChanged(puck(), puck(pos = casi), mpp))
        assertTrue(leadVisiblyChanged(puck(), puck(pos = lejos), mpp))
        // Alejado, los mismos 10 cm son una fracción de píxel.
        assertFalse(leadVisiblyChanged(puck(), puck(pos = lejos), 5.0))
    }

    @Test
    fun lo_que_cambia_el_dibujo_siempre_cuenta() {
        assertTrue(leadVisiblyChanged(null, puck(), mpp), "primer dibujo")
        assertTrue(leadVisiblyChanged(puck(), puck(), 0.0), "sin escala conocida se redibuja")
        assertTrue(leadVisiblyChanged(puck(acc = 8f), puck(acc = 20f), mpp), "el halo de precisión")
        assertTrue(leadVisiblyChanged(puck(heading = null), puck(heading = 90f), mpp), "aparece el cono")
        assertTrue(leadVisiblyChanged(puck(), MapMarkers(), mpp), "desaparece el puck")
        val arrow = MapMarkers(navArrow = NavArrowMarker(sol, 10f))
        assertFalse(leadVisiblyChanged(arrow, MapMarkers(navArrow = NavArrowMarker(sol, 10.5f)), mpp))
        assertTrue(leadVisiblyChanged(arrow, MapMarkers(navArrow = NavArrowMarker(sol, 14f)), mpp))
        assertTrue(leadVisiblyChanged(arrow, MapMarkers(navArrow = NavArrowMarker(sol, 10f, speedMps = 5f)), mpp))
    }
}
