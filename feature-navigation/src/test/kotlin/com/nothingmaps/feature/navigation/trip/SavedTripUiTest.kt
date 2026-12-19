package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.domain.trips.toSavedTrip
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Lista del historial (pestaña «Rutas») y el resumen de un viaje guardado. */
class SavedTripUiTest {

    private val format = FormatUseCase()
    private val zone = ZoneId.of("Europe/Madrid")
    private val track = List(200) { i -> LatLng(37.15 + i * 5e-5, -1.89) }
    private val summary = TripSummary(12_430.0, 48 * 60.0, 55 * 60.0, 15.5, 33.6, track)
    private val ended = ZonedDateTime.of(2026, 9, 27, 4, 18, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun fecha_corta_en_espanol() {
        assertEquals("27 sept, 04:18", shortDateTime(ended, zone))
        assertEquals("3 ene, 21:05", shortDateTime(ZonedDateTime.of(2027, 1, 3, 21, 5, 0, 0, zone).toInstant().toEpochMilli(), zone))
    }

    @Test
    fun fila_sin_destino_con_el_titulo_del_modo_y_con_destino_con_su_nombre() {
        val free = summary.toSavedTrip("a", TravelMode.BICI, ended, arrived = false, destinationName = null).toRowUi(format, zone)
        assertEquals("Ruta en bici", free.title)
        assertEquals("27 sept, 04:18 · 12 km · 48 min", free.subtitle)
        assertEquals("Paseo", defaultTripTitle(TravelMode.PIE))

        val nav = summary.toSavedTrip("b", TravelMode.COCHE, ended, arrived = true, destinationName = "Montíba").toRowUi(format, zone)
        assertEquals("Montíba", nav.title)
    }

    @Test
    fun el_resumen_guardado_es_el_mismo_de_fin_de_ruta_con_la_traza_entera() {
        val elevation = ElevationProfile(listOf(ElevationSample(0.0, 10.0), ElevationSample(20.0, 14.0)), 10.0, 14.0, 4.0, 0.0, 20.0)
        val bike = summary.toSavedTrip("a", TravelMode.BICI, ended, arrived = false, destinationName = null, elevation = elevation)
            .toTripEndUi(format)

        assertFalse(bike.arrived)                                 // «Ruta terminada»
        assertEquals(summary.toStats(format), bike.stats)
        assertNotNull(bike.elevation)
        assertEquals(track.size, bike.trace!!.route.geometry.size)
        assertEquals(TravelMode.BICI, bike.trace!!.route.mode)

        val car = summary.toSavedTrip("c", TravelMode.COCHE, ended, arrived = true, destinationName = null, elevation = elevation)
            .toTripEndUi(format)
        assertNull(car.elevation)                                 // en coche no hay altimetría en el resumen
        assertEquals(TravelMode.COCHE, car.trace!!.route.mode)    // pero en el historial sí su traza
    }
}
