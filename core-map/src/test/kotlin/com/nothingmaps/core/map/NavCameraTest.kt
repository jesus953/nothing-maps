package com.nothingmaps.core.map

import com.nothingmaps.core.model.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NavCameraTest {
    @Test
    fun cocheZoomStaysInContractRange() {
        assertTrue(NavCamera.zoomFor(TravelMode.COCHE, 40) in 16.5..17.5)
    }

    @Test
    fun cocheZoomDecreasesAsSpeedIncreases() {
        val slow = NavCamera.zoomFor(TravelMode.COCHE, 10)
        val fast = NavCamera.zoomFor(TravelMode.COCHE, 100)
        assertTrue(fast < slow, "a mas velocidad, menos zoom (se ve mas via por delante)")
    }

    @Test
    fun cocheZoomWithoutSpeedIsSameAsStopped() {
        assertEquals(NavCamera.zoomFor(TravelMode.COCHE, 0), NavCamera.zoomFor(TravelMode.COCHE, null))
    }

    @Test
    fun pieZoomIsFixedAt18() {
        assertEquals(18.0, NavCamera.zoomFor(TravelMode.PIE, 5))
        assertEquals(18.0, NavCamera.zoomFor(TravelMode.PIE, null))
    }

    @Test
    fun biciZoomIsFixedAt17() {
        assertEquals(17.0, NavCamera.zoomFor(TravelMode.BICI, 20))
    }

    @Test
    fun onlyCocheTiltsCamera() {
        assertEquals(45.0, NavCamera.pitchFor(TravelMode.COCHE))
        assertEquals(0.0, NavCamera.pitchFor(TravelMode.PIE))
        assertEquals(0.0, NavCamera.pitchFor(TravelMode.BICI))
    }
}
