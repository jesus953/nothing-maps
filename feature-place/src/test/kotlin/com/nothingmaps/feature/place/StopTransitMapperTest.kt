package com.nothingmaps.feature.place

import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.feature.place.TransitFixtures.VIENNA
import com.nothingmaps.feature.place.TransitFixtures.bus77A
import com.nothingmaps.feature.place.TransitFixtures.departure
import com.nothingmaps.feature.place.TransitFixtures.now
import com.nothingmaps.feature.place.TransitFixtures.s7
import com.nothingmaps.feature.place.TransitFixtures.tram71
import com.nothingmaps.feature.place.TransitFixtures.tramO
import com.nothingmaps.feature.place.TransitFixtures.u3
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Conversión de los modelos de transporte a los de la ficha ([StopTransitMapper]). Los tests corren en español. */
class StopTransitMapperTest {

    private fun build(
        lines: List<TransitLine>? = emptyList(),
        departures: List<com.nothingmaps.core.model.TransitDeparture>? = emptyList(),
        category: PoiCategory = PoiCategory.TRANVIA,
        nowMs: Long = now,
        error: Boolean = false,
        linesExpanded: Boolean = false,
        departuresExpanded: Boolean = false,
    ) = StopTransitMapper.build(
        category = category,
        lines = lines,
        departures = departures,
        nowMs = nowMs,
        loading = false,
        refreshing = false,
        error = error,
        linesExpanded = linesExpanded,
        departuresExpanded = departuresExpanded,
    )

    @Test
    fun agrupa_por_modo_con_el_de_la_parada_primero_y_sin_repetidas() {
        val groups = StopTransitMapper.lineGroups(
            listOf(bus77A, s7, tramO, u3, tram71, tramO.copy(name = " O ")),
            PoiCategory.TRANVIA,
            expanded = false,
        )
        assertEquals(listOf(TransitMode.TRANVIA, TransitMode.METRO, TransitMode.TREN, TransitMode.BUS), groups.map { it.mode })
        assertEquals(listOf("O", "71"), groups.first().lines.map { it.name })
        assertEquals("Tranvía", groups.first().modeLabel)
        assertEquals(0xFFC4161C.toInt(), groups.first().lines.first().colorArgb)
    }

    @Test
    fun una_estacion_con_muchisimas_lineas_ensena_las_primeras_y_mas_n() {
        val trains = (1..14).map { TransitLine("S$it", TransitMode.TREN) }
        val collapsed = StopTransitMapper.lineGroups(trains, PoiCategory.TREN, expanded = false).single()
        assertEquals(StopTransitMapper.LINES_PER_GROUP, collapsed.lines.size)
        assertEquals(14 - StopTransitMapper.LINES_PER_GROUP, collapsed.hidden)
        assertEquals("S1", collapsed.lines.first().name)

        val expanded = StopTransitMapper.lineGroups(trains, PoiCategory.TREN, expanded = true).single()
        assertEquals(14, expanded.lines.size)
        assertEquals(0, expanded.hidden)
    }

    @Test
    fun no_esconde_una_sola_linea_detras_de_un_mas_uno() {
        val trains = (1..StopTransitMapper.LINES_PER_GROUP + 1).map { TransitLine("R$it", TransitMode.TREN) }
        val group = StopTransitMapper.lineGroups(trains, PoiCategory.TREN, expanded = false).single()
        assertEquals(trains.size, group.lines.size)
        assertEquals(0, group.hidden)
    }

    @Test
    fun salidas_ordenadas_por_hora_y_con_la_hora_de_la_zona_de_la_parada() {
        val ui = assertNotNull(
            build(
                departures = listOf(
                    departure(tram71, 8, headsign = "Schottentor"),
                    departure(tramO, 0, headsign = "Praterstern"),
                    departure(bus77A, 3, headsign = "Hauptbahnhof", track = "2"),
                ),
            ),
        )
        assertEquals(listOf("O", "77A", "71"), ui.departures.map { it.line.name })
        val first = ui.departures[0]
        assertEquals("ahora", first.departsIn)
        assertEquals("14:30", first.clock) // 13:30 UTC en Viena
        val bus = ui.departures[1]
        assertEquals("en 3 min", bus.departsIn)
        assertEquals("14:33", bus.clock)
        assertEquals("Andén 2", bus.platform)
        assertEquals("Hauptbahnhof", bus.headsign)
        assertEquals("77A, hacia Hauptbahnhof, Andén 2, en 3 min, 14:33", bus.description)
    }

    @Test
    fun la_hora_es_la_de_la_parada_aunque_el_movil_este_en_otra_zona() {
        val lisboa = assertNotNull(build(departures = listOf(departure(tramO, 5, zoneId = "Europe/Lisbon")))).departures.single()
        val viena = assertNotNull(build(departures = listOf(departure(tramO, 5, zoneId = VIENNA)))).departures.single()
        assertEquals("13:35", lisboa.clock)
        assertEquals("14:35", viena.clock)
    }

    @Test
    fun a_partir_de_una_hora_la_cuenta_atras_es_la_hora_y_no_se_repite() {
        val d = assertNotNull(build(departures = listOf(departure(s7, 75)))).departures.single()
        assertEquals("15:45", d.departsIn)
        assertNull(d.clock)
    }

    @Test
    fun salida_con_retraso_en_tiempo_real() {
        val d = assertNotNull(build(departures = listOf(departure(tram71, 4, delayMin = 3)))).departures.single()
        assertEquals("en 7 min", d.departsIn) // cuenta con la hora real
        assertEquals("14:37", d.clock)
        assertEquals("+3 min", d.delay)
        assertTrue(d.late)
        assertFalse(d.cancelled)
        assertTrue(d.description.endsWith("con 3 min de retraso"), d.description)
    }

    @Test
    fun sin_tiempo_real_no_hay_retraso() {
        val d = assertNotNull(build(departures = listOf(departure(tram71, 4)))).departures.single()
        assertNull(d.delay)
        assertFalse(d.late)
    }

    @Test
    fun salida_cancelada_sin_cuenta_atras_y_con_la_hora_programada() {
        val d = assertNotNull(build(departures = listOf(departure(bus77A, 10, delayMin = 2, cancelled = true)))).departures.single()
        assertTrue(d.cancelled)
        assertEquals("Cancelado", d.departsIn)
        assertEquals("14:40", d.clock)
        assertNull(d.delay)
        assertEquals("77A, hacia Börse, Cancelado, 14:40", d.description)
    }

    @Test
    fun sin_destino_usa_el_nombre_largo_o_el_modo() {
        val longName = assertNotNull(
            build(departures = listOf(departure(tramO.copy(longName = "Ring-Rundlinie"), 2, headsign = null))),
        ).departures.single()
        assertEquals("Ring-Rundlinie", longName.headsign)
        val mode = assertNotNull(build(departures = listOf(departure(tramO, 2, headsign = " ")))).departures.single()
        assertEquals("Tranvía", mode.headsign)
    }

    @Test
    fun seis_a_la_vista_y_ver_mas_para_el_resto() {
        val twelve = (0 until 12).map { departure(tram71, it * 4) }
        val collapsed = assertNotNull(build(departures = twelve))
        assertEquals(StopTransitMapper.VISIBLE_DEPARTURES, collapsed.departures.size)
        assertEquals(6, collapsed.hiddenDepartures)
        val expanded = assertNotNull(build(departures = twelve, departuresExpanded = true))
        assertEquals(12, expanded.departures.size)
        assertTrue(expanded.departuresExpanded)
    }

    @Test
    fun las_que_ya_han_pasado_se_quitan_y_si_pasan_todas_lo_dice() {
        val list = listOf(departure(tramO, 0), departure(tram71, 5))
        val later = assertNotNull(build(departures = list, nowMs = now + 2 * 60_000L))
        assertEquals(listOf("71"), later.departures.map { it.line.name })
        assertFalse(later.exhausted)

        val gone = assertNotNull(build(departures = list, nowMs = now + 20 * 60_000L))
        assertTrue(gone.departures.isEmpty())
        assertTrue(gone.exhausted)
    }

    @Test
    fun sin_lineas_ni_salidas_no_se_pinta_pero_con_error_si() {
        assertNull(build(lines = emptyList(), departures = emptyList()))
        assertNull(build(lines = null, departures = emptyList()))
        val error = assertNotNull(build(lines = null, departures = null, error = true))
        assertTrue(error.error)
        assertFalse(error.noDepartures)
    }

    @Test
    fun con_lineas_y_sin_salidas_avisa_de_que_no_hay_salidas_proximas() {
        val ui = assertNotNull(build(lines = listOf(tramO), departures = emptyList()))
        assertTrue(ui.noDepartures)
        assertEquals(1, ui.lineGroups.size)
    }

    @Test
    fun cada_categoria_de_parada_prefiere_su_modo() {
        assertEquals(TransitMode.BUS, StopTransitMapper.modeOf(PoiCategory.BUS))
        assertEquals(TransitMode.METRO, StopTransitMapper.modeOf(PoiCategory.METRO))
        assertEquals(TransitMode.TELEFERICO, StopTransitMapper.modeOf(PoiCategory.TELEFERICO))
        assertNull(StopTransitMapper.modeOf(PoiCategory.CAFE))
    }
}
