package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Mini velocímetro: velocidad del fix o calculada, mediana de 3, entero, 0 parado y 1 actualización por segundo. */
class SpeedSmootherTest {

    private val start = LatLng(37.15, -1.89)
    private val straight = RouteGeometry(listOf(start, LatLng(37.15 + 1_000.0 / 111_195.0, -1.89)))

    private fun fix(t: Long, speedKmh: Double?, lat: Double = start.lat) =
        LocationFix(LatLng(lat, start.lon), 5f, 0f, speedKmh?.let { (it / 3.6).toFloat() }, t)

    @Test
    fun usa_la_velocidad_del_fix_redondeada() {
        val smoother = SpeedSmoother()
        assertEquals(18, smoother.add(fix(0, 18.3)))
        assertEquals(18, smoother.add(fix(1_000, 17.8)))   // mediana de 18,3 y 17,8 = 18,05
    }

    @Test
    fun sin_velocidad_en_el_fix_la_calcula_con_los_ultimos_fixes() {
        // TraceSimulator a 5 m/s = 18 km/h, sin velocidad en los fixes.
        val fixes = TraceSimulator(straight).fixes(speedMps = 5.0).map { it.copy(speedMps = null) }
        val smoother = SpeedSmoother()

        assertNull(smoother.add(fixes[0]))                  // un solo fix: aún no hay velocidad
        val shown = fixes.drop(1).take(20).map { smoother.add(it) }
        assertEquals(18, shown.last())
    }

    @Test
    fun un_pico_suelto_no_se_ve_por_la_mediana() {
        val smoother = SpeedSmoother()
        smoother.add(fix(0, 20.0))
        smoother.add(fix(1_000, 21.0))
        assertEquals(21, smoother.add(fix(2_000, 95.0)))    // mediana de 20, 21, 95
        assertEquals(22, smoother.add(fix(3_000, 22.0)))    // mediana de 21, 95, 22
    }

    @Test
    fun parado_o_casi_es_cero() {
        val smoother = SpeedSmoother()
        smoother.add(fix(0, 0.4))
        smoother.add(fix(1_000, 0.9))
        assertEquals(0, smoother.add(fix(2_000, 0.7)))
        // Arranca: en cuanto la mediana pasa de 1 km/h deja de ser 0.
        smoother.add(fix(3_000, 6.0))
        assertEquals(6, smoother.add(fix(4_000, 6.2)))
    }

    @Test
    fun como_mucho_una_actualizacion_por_segundo() {
        val smoother = SpeedSmoother()
        assertEquals(10, smoother.add(fix(0, 10.0)))
        assertEquals(10, smoother.add(fix(200, 30.0)))      // 0,2 s: se queda en 10
        assertEquals(10, smoother.add(fix(400, 30.0)))
        assertEquals(30, smoother.add(fix(1_000, 30.0)))    // 1 s: mediana de 30, 30, 30
    }

    @Test
    fun ignora_fixes_desordenados_y_vuelve_a_empezar_con_reset() {
        val smoother = SpeedSmoother()
        smoother.add(fix(5_000, 12.0))
        assertEquals(12, smoother.add(fix(4_000, 40.0)))
        smoother.reset()
        assertNull(smoother.current)
        assertEquals(40, smoother.add(fix(4_000, 40.0)))
    }

    @Test
    fun la_velocidad_caduca_a_los_3_s_sin_fixes() {
        val smoother = SpeedSmoother()
        assertNull(smoother.valueAt(0))                       // sin fixes
        smoother.add(fix(0, 25.0), receivedAtMs = 50_000)
        assertEquals(25, smoother.valueAt(52_000))
        assertEquals(25, smoother.valueAt(53_000))
        assertNull(smoother.valueAt(53_001))                  // túnel: nada congelado en pantalla
        smoother.add(fix(9_000, 24.0), receivedAtMs = 59_000)
        assertEquals(25, smoother.valueAt(59_500))            // vuelve (mediana de 25 y 24 = 24,5 → 25)
    }
}
