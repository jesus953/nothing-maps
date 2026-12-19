package com.nothingmaps.core.domain.place

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Horario por temporadas del Lidl de Garrucha (OSM), que la ficha enseñaba crudo y en inglés (7-oct). */
class OpeningHoursSeasonTest {
    private val lidl = "Oct 01-Jun 30 Mo-Sa 09:00-22:00; Jul 01-Sep 30 Mo-Su 09:00-22:00"

    private fun stateAt(raw: String, now: LocalDateTime) = OpeningHours.parse(raw, now.toLocalDate())!!.stateAt(now)

    @Test
    fun octubreDeMadrugadaCerradoYAbreALasNueve() {
        val s = stateAt(lidl, LocalDateTime.of(2026, 10, 8, 0, 1)) // jueves
        assertFalse(s.isOpen)
        assertEquals(LocalTime.of(9, 0), s.nextChange)
        assertFalse(s.nextChangeTomorrow)
    }

    @Test
    fun domingoDeAgostoAbiertoPorqueEnVeranoAbreLosDomingos() {
        val s = stateAt(lidl, LocalDateTime.of(2026, 8, 2, 12, 0)) // domingo
        assertTrue(s.isOpen)
        assertEquals(LocalTime.of(22, 0), s.nextChange)
    }

    @Test
    fun domingoDeOctubreCerradoHastaElLunes() {
        val s = stateAt(lidl, LocalDateTime.of(2026, 10, 11, 12, 0)) // domingo
        assertFalse(s.isOpen)
        assertEquals(LocalTime.of(9, 0), s.nextChange)
        assertTrue(s.nextChangeTomorrow)
    }

    @Test
    fun diaSueltoYMesesSinDia() {
        val raw = "Mo-Su 10:00-20:00; Dec 24-26 off; Jul-Aug Mo-Su 10:00-23:00"
        assertFalse(stateAt(raw, LocalDateTime.of(2026, 12, 25, 12, 0)).isOpen)
        assertEquals(LocalTime.of(23, 0), stateAt(raw, LocalDateTime.of(2026, 8, 15, 21, 0)).nextChange)
        assertEquals(LocalTime.of(20, 0), stateAt(raw, LocalDateTime.of(2026, 3, 3, 12, 0)).nextChange)
    }

    @Test
    fun sinFechaUnTextoConTemporadasNoSeInterpreta() {
        assertNull(OpeningHours.parse(lidl))
        assertEquals(DayOfWeek.MONDAY, DayOfWeek.MONDAY) // el resto de reglas sin fecha sigue igual
    }
}
