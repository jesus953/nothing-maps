package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.ElevationStatsUseCase
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import kotlin.test.assertSame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Formateo del resumen de fin de ruta y reducción del perfil a las 47 columnas del DotBar. */
class TripSummaryUiTest {

    private val format = FormatUseCase()

    @Test
    fun los_cuatro_datos_del_resumen() {
        val summary = TripSummary(
            distanceM = 12_430.0, movingTimeS = 48 * 60.0, elapsedS = 55 * 60.0,
            avgSpeedKmh = 15.5, maxSpeedKmh = 33.6, track = emptyList(),
        )
        assertEquals(
            listOf("12" to "km", "48" to "min", "16" to "km/h media", "34" to "km/h máx."),
            summary.toStats(format),
        )
    }

    @Test
    fun mas_de_una_hora_va_en_horas_y_minutos_y_lo_corto_en_metros() {
        val summary = TripSummary(850.0, 72 * 60.0, 80 * 60.0, 4.8, 6.1, emptyList())
        val stats = summary.toStats(format)
        assertEquals("850" to "m", stats[0])
        assertEquals("1:12" to "h", stats[1])
    }

    @Test
    fun el_perfil_se_reduce_a_47_columnas_sin_perder_la_forma() {
        val heights = List(500) { i -> i.toFloat() }   // rampa
        val columns = resampleHeights(heights, TRIP_PROFILE_COLUMNS)
        assertEquals(TRIP_PROFILE_COLUMNS, columns.size)
        assertTrue(columns.zipWithNext().all { (a, b) -> b > a }, "la rampa sigue subiendo")
        assertEquals(TRIP_PROFILE_COLUMNS, resampleHeights(listOf(1f, 2f, 3f), TRIP_PROFILE_COLUMNS).size)
        assertTrue(resampleHeights(emptyList(), TRIP_PROFILE_COLUMNS).isEmpty())
    }

    @Test
    fun altimetria_de_la_traza_con_subida_bajada_y_pendiente() {
        val profile = ElevationStatsUseCase()(
            listOf(ElevationSample(0.0, 10.0), ElevationSample(20.0, 12.0), ElevationSample(40.0, 14.0), ElevationSample(60.0, 11.0)),
        )
        val ui = profile.toTripElevationUi(format)!!
        assertEquals("+4 m", ui.gainLabel)
        assertEquals("-3 m", ui.lossLabel)
        assertEquals("10", ui.minLabel)
        assertEquals("14", ui.maxLabel)
        assertEquals(TRIP_PROFILE_COLUMNS, ui.heights.size)
        assertNull(ElevationStatsUseCase()(listOf(ElevationSample(0.0, 1.0))).toTripElevationUi(format))
    }

    @Test
    fun la_traza_va_entera_con_la_linea_del_modo_tambien_en_coche() {
        val track = List(5_000) { i -> LatLng(37.15 + i * 1e-5, -1.89 + (i % 50) * 2e-5) }

        val bike = tripTraceUi(TravelMode.BICI, track)!!
        assertSame(track, bike.route.geometry)            // sin simplificar
        assertEquals(TravelMode.BICI, bike.route.mode)    // guiones amarillos (§5)
        assertEquals(RouteRole.PRINCIPAL, bike.route.role)
        assertNull(bike.route.traveledM)                  // sin tramo «recorrido» en gris
        assertEquals(track.first(), bike.start)
        assertEquals(track.last(), bike.end)
        assertTrue(track.all { it.lat in bike.bounds.south..bike.bounds.north && it.lon in bike.bounds.west..bike.bounds.east })

        assertEquals(TravelMode.PIE, tripTraceUi(TravelMode.PIE, track)!!.route.mode)
        val car = tripTraceUi(TravelMode.COCHE, track)!!
        assertSame(track, car.route.geometry)             // el coche también: línea roja continua (§5)
        assertEquals(TravelMode.COCHE, car.route.mode)
        assertEquals(track.last(), car.end)
        assertNull(tripTraceUi(TravelMode.COCHE, track.take(1)))
        assertNull(tripTraceUi(TravelMode.PIE, track.take(1)))
    }

    @Test
    fun una_traza_casi_puntual_se_encuadra_con_un_minimo_de_150_m() {
        val p = LatLng(37.15, -1.89)
        val box = traceBounds(listOf(p, LatLng(p.lat + 1e-5, p.lon)), TRIP_TRACE_MIN_SPAN_M)
        assertEquals(150.0, (box.north - box.south) * 111_195.0, 0.5)
        assertEquals(150.0, (box.east - box.west) * 111_195.0 * Math.cos(Math.toRadians(37.15)), 0.5)
        assertTrue(p.lat in box.south..box.north && p.lon in box.west..box.east)
    }
}
