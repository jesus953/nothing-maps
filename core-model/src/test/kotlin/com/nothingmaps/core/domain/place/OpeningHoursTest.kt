package com.nothingmaps.core.domain.place

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpeningHoursTest {

    // 2026-10-05 es lunes.
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 4 + day, hour, minute) // day 1 = lunes

    @Test
    fun tienda_con_dos_tramos_entre_semana_y_sabado_por_la_manana() {
        val h = OpeningHours.parse("Mo-Fr 09:00-14:00,17:00-20:00; Sa 09:00-14:00")!!

        val morning = h.stateAt(at(1, 10))
        assertTrue(morning.isOpen)
        assertEquals(LocalTime.of(14, 0), morning.nextChange)
        assertNull(morning.nextChangeDay)

        val siesta = h.stateAt(at(1, 15))
        assertFalse(siesta.isOpen)
        assertEquals(LocalTime.of(17, 0), siesta.nextChange)
        assertNull(siesta.nextChangeDay)
        assertFalse(siesta.nextChangeTomorrow)

        val evening = h.stateAt(at(1, 19, 30))
        assertTrue(evening.isOpen)
        assertEquals(LocalTime.of(20, 0), evening.nextChange)
    }

    @Test
    fun cerrado_de_noche_abre_manana_o_el_lunes() {
        val h = OpeningHours.parse("Mo-Fr 09:00-14:00,17:00-20:00; Sa 09:00-14:00")!!

        val mondayNight = h.stateAt(at(1, 21))
        assertFalse(mondayNight.isOpen)
        assertEquals(LocalTime.of(9, 0), mondayNight.nextChange)
        assertTrue(mondayNight.nextChangeTomorrow)

        val saturdayAfternoon = h.stateAt(at(6, 16))
        assertFalse(saturdayAfternoon.isOpen)
        assertEquals(LocalTime.of(9, 0), saturdayAfternoon.nextChange)
        assertEquals(DayOfWeek.MONDAY, saturdayAfternoon.nextChangeDay) // el domingo no hay regla
    }

    @Test
    fun domingo_off_y_reglas_posteriores_sustituyen_a_las_anteriores() {
        val h = OpeningHours.parse("Mo-Su 08:00-22:00; Su off")!!
        assertTrue(h.stateAt(at(6, 12)).isOpen)
        val sunday = h.stateAt(at(7, 12))
        assertFalse(sunday.isOpen)
        assertEquals(LocalTime.of(8, 0), sunday.nextChange)
        assertTrue(sunday.nextChangeTomorrow)
    }

    @Test
    fun veinticuatro_siete_siempre_abierto_sin_proximo_cambio() {
        val h = OpeningHours.parse("24/7")!!
        assertTrue(h.isAlwaysOpen)
        val s = h.stateAt(at(3, 3))
        assertTrue(s.isOpen)
        assertNull(s.nextChange)
    }

    @Test
    fun horario_de_madrugada_cruza_la_medianoche() {
        val h = OpeningHours.parse("Fr,Sa 20:00-02:00")!!
        // Sábado 01:00 sigue abierto por el tramo del viernes; cierra a las 02:00 del mismo día.
        val s = h.stateAt(at(6, 1))
        assertTrue(s.isOpen)
        assertEquals(LocalTime.of(2, 0), s.nextChange)
        assertNull(s.nextChangeDay)
        // Viernes 23:00 abierto: cierra «mañana» a las 02:00.
        val friday = h.stateAt(at(5, 23))
        assertTrue(friday.isOpen)
        assertEquals(LocalTime.of(2, 0), friday.nextChange)
        assertTrue(friday.nextChangeTomorrow)
    }

    @Test
    fun cerrar_justo_a_medianoche_es_hoy_a_las_0000() {
        val h = OpeningHours.parse("Mo-Su 10:00-24:00")!!
        val s = h.stateAt(at(2, 20))
        assertTrue(s.isOpen)
        assertEquals(LocalTime.of(0, 0), s.nextChange)
        assertFalse(s.nextChangeTomorrow)
    }

    @Test
    fun festivos_se_ignoran_y_una_regla_sin_dias_vale_todos_los_dias() {
        val h = OpeningHours.parse("10:00-18:00; PH off")!!
        assertTrue(h.stateAt(at(4, 12)).isOpen)
        assertFalse(h.stateAt(at(4, 19)).isOpen)
    }

    @Test
    fun lo_que_no_se_sabe_interpretar_devuelve_null_para_enseñar_el_texto() {
        assertNull(OpeningHours.parse("Jun-Sep Mo-Su 10:00-20:00"))
        assertNull(OpeningHours.parse("sunrise-sunset"))
        assertNull(OpeningHours.parse("Mo-Fr 09:00-18:00 \"con cita previa\""))
        assertNull(OpeningHours.parse("según temporada"))
        assertNull(OpeningHours.parse(""))
        assertNull(OpeningHours.parse(null))
    }

    @Test
    fun espacios_extra_y_dias_sueltos() {
        val h = OpeningHours.parse(" Mo,We,Fr  09:00-13:00 , 16:00-19:00 ")
        assertNotNull(h)
        assertTrue(h.stateAt(at(3, 10)).isOpen)
        assertFalse(h.stateAt(at(2, 10)).isOpen)
    }
}
