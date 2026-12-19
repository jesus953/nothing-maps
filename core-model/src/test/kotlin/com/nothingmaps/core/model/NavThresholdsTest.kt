package com.nothingmaps.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavThresholdsTest {
    @Test
    fun coche_avisos_400_150_30_desvio_40() {
        val t = NavThresholds.forMode(TravelMode.COCHE)
        assertEquals(400.0, t.announceM[AnnounceStage.LEJOS])
        assertEquals(150.0, t.announceM[AnnounceStage.CERCA])
        assertEquals(30.0, t.announceM[AnnounceStage.AHORA])
        assertEquals(40.0, t.offRouteM)
    }

    @Test
    fun pie_avisos_60_10_desvio_25_sin_lejos() {
        val t = NavThresholds.forMode(TravelMode.PIE)
        assertNull(t.announceM[AnnounceStage.LEJOS])
        assertEquals(60.0, t.announceM[AnnounceStage.CERCA])
        assertEquals(10.0, t.announceM[AnnounceStage.AHORA])
        assertEquals(25.0, t.offRouteM)
    }

    @Test
    fun bici_avisos_120_15_desvio_30_sin_lejos() {
        val t = NavThresholds.forMode(TravelMode.BICI)
        assertNull(t.announceM[AnnounceStage.LEJOS])
        assertEquals(120.0, t.announceM[AnnounceStage.CERCA])
        assertEquals(15.0, t.announceM[AnnounceStage.AHORA])
        assertEquals(30.0, t.offRouteM)
    }

    @Test
    fun valores_por_defecto_iguales_en_los_tres_modos() {
        TravelMode.entries.map { NavThresholds.forMode(it) }.forEach {
            assertTrue(it.offRouteSamples in 3..4)
            assertEquals(15.0, it.arrivalAlongM)
            assertEquals(20.0, it.arrivalRadiusM)
            assertEquals(5_000L, it.rerouteCooldownMs)
            assertEquals(2_000L, it.rerouteRetryBaseMs)
            assertEquals(2, it.strongOffRouteSamples)
        }
    }

    @Test
    fun muestras_de_desvio_por_modo_coche_3_bici_3_pie_4() {
        assertEquals(3, NavThresholds.forMode(TravelMode.COCHE).offRouteSamples)
        assertEquals(3, NavThresholds.forMode(TravelMode.BICI).offRouteSamples)
        assertEquals(4, NavThresholds.forMode(TravelMode.PIE).offRouteSamples)
    }
}
