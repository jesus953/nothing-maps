package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import org.junit.Assert.assertTrue
import org.junit.Test

/** Coche a 120 km/h con un fix por segundo (prueba Olmar → Garrucha del 7-oct, resumen salió a 0 m). */
class TripRecorderFastCarTest {
    @Test
    fun cocheA120SumaDistanciaYTiempo() {
        val rec = TripRecorder()
        val start = LatLng(37.1524, -1.8945)
        val mps = 120 / 3.6
        for (i in 0..120) {
            val north = i * mps
            val p = LatLng(start.lat + north / 111_320.0, start.lon)
            rec.add(LocationFix(p, 4f, null, null, 1_000_000L + i * 1000L))
        }
        val s = rec.summary()
        assertTrue(s.distanceM > 3_500)
    }

    @Test
    fun unPrimerFixLejanoNoArruinaElViaje() {
        val rec = TripRecorder()
        // Primer fix del GPS real a 50 km (Purchena) y luego el recorrido de verdad desde Olmar a 180 km/h.
        rec.add(LocationFix(LatLng(37.3466, -2.3600), 4f, null, null, 999_000L))
        val start = LatLng(37.1524, -1.8945)
        for (i in 0..60) {
            val p = LatLng(start.lat + i * 50.0 / 111_320.0, start.lon)
            rec.add(LocationFix(p, 4f, null, null, 1_000_000L + i * 1000L))
        }
        val s = rec.summary()
        assertTrue("distancia ${s.distanceM}", s.distanceM in 2_800.0..3_100.0)
        assertTrue("la traza no debe incluir Purchena", s.track.all { it.lat < 37.2 })
    }
}
