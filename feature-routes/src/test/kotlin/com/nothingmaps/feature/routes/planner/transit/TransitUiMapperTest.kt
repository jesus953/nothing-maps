package com.nothingmaps.feature.routes.planner.transit

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TransitItinerary
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.model.TransitChainItemUi
import com.nothingmaps.core.ui.model.TransitRailUi
import com.nothingmaps.core.ui.model.TransitTimelineRowUi
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.flixbus
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.rex
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.ride
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.stop
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.u3
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.u6
import com.nothingmaps.feature.routes.planner.transit.TransitFixtures.bus83
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Before

/** Conversión de los viajes de transporte a los `…Ui` de la pestaña y a las rutas del mapa (textos en español). */
class TransitUiMapperTest {

    private val mapper = TransitUiMapper()

    @Before
    fun setUp() {
        Lang.forced = Lang.ES
    }

    @After
    fun tearDown() {
        Lang.forced = null
    }

    @Test
    fun opcion_urbana_con_franja_en_la_hora_de_la_parada_y_cadena() {
        val o = mapper.option(TransitFixtures.urbana())
        assertEquals(listOf("12" to "min"), o.duration)
        assertEquals("12 min", o.durationLabel)
        // 13:26Z en Viena (UTC+1). El origen a pie no trae zona: vale la de la primera parada que la trae.
        assertEquals("14:26 – 14:38", o.timeRange)
        assertEquals(
            listOf(TransitChainItemUi.Walk("3"), TransitChainItemUi.Ride(lineUi(u6)), TransitChainItemUi.Walk("5")),
            o.chain,
        )
        assertEquals("Sale a las 14:29 de Westbahnhof", o.departure)
        assertEquals(TransitFixtures.ms("2026-12-27T13:29:00Z"), o.departureEpochMs)
        assertEquals("Europe/Vienna", o.departureZoneId)
        assertEquals("Sin transbordos", o.transfers)
        assertEquals("560 m a pie", o.walk)
        assertNull(o.delay)
        assertFalse(o.cancelled)
        assertFalse(o.hasAlerts)
    }

    @Test
    fun franja_horaria_con_la_zona_de_cada_parada() {
        // Lisboa (UTC+0) → Madrid (UTC+1): cada hora en la zona de su parada, no en la del móvil.
        val lisboa = stop("Lisboa Santa Apolónia", LatLng(38.7139, -9.1225), zone = "Europe/Lisbon")
        val madrid = stop("Madrid Chamartín", LatLng(40.4722, -3.6825), zone = "Europe/Madrid")
        val noche = TransitItinerary(listOf(ride(rex, "Madrid", lisboa, madrid, "2026-12-27T21:00:00Z", "2026-12-28T07:00:00Z")))
        val o = mapper.option(noche)
        assertEquals("21:00 – 08:00", o.timeRange)
        assertEquals(listOf("10" to "h"), o.duration)
        assertEquals("Sale a las 21:00 de Lisboa Santa Apolónia", o.departure)
    }

    @Test
    fun cadena_larga_sin_los_transbordos_a_pie_de_nada() {
        val o = mapper.option(TransitFixtures.vienaBratislava())
        assertEquals(listOf("1" to "h", "27" to "min"), o.duration)
        assertEquals("1 h 27 min", o.durationLabel)
        assertEquals("14:55 – 16:22", o.timeRange)
        assertEquals(
            listOf(
                TransitChainItemUi.Walk("6"),
                TransitChainItemUi.Ride(lineUi(u3)),
                // El paso de 20 s de Wien Erdberg a la terminal no sale; el de 4 min en Bratislava sí.
                TransitChainItemUi.Ride(lineUi(flixbus)),
                TransitChainItemUi.Walk("4"),
                TransitChainItemUi.Ride(lineUi(bus83)),
                TransitChainItemUi.Walk("2"),
            ),
            o.chain,
        )
        assertEquals("2 transbordos", o.transfers)
        assertEquals("Sale a las 15:01 de Wien Stephansplatz", o.departure)
    }

    @Test
    fun opcion_cancelada_y_con_retraso() {
        val cancelada = mapper.option(TransitFixtures.urbana(cancelled = true))
        assertTrue(cancelada.cancelled)

        val tarde = mapper.option(TransitFixtures.urbana(delayMin = 3))
        assertEquals("+3 min", tarde.delay)
        // La salida que se enseña es la real (con el retraso), no la programada.
        assertEquals("Sale a las 14:32 de Westbahnhof", tarde.departure)
    }

    @Test
    fun la_mejor_es_la_mas_rapida_que_no_este_cancelada() {
        val rapidaCancelada = TransitFixtures.urbana(startMin = 20, cancelled = true)
        val urbana = TransitFixtures.urbana(startMin = 26)
        val larga = TransitFixtures.vienaBratislava()
        assertEquals(urbana, mapper.best(listOf(larga, rapidaCancelada, urbana)))
        assertNull(mapper.best(listOf(rapidaCancelada)))
        assertEquals("12 min", mapper.tabLabel(urbana))
        assertEquals("1 h 27 min", mapper.tabLabel(larga))
    }

    @Test
    fun detalle_con_parada_de_subida_paradas_intermedias_y_tramos_a_pie() {
        val rows = mapper.detail(TransitFixtures.urbana(), originName = "Tu ubicación", destinationName = "Meidlinger Markt").rows
        val u6Rail = TransitRailUi(u6.colorArgb)
        assertEquals(
            listOf(
                TransitTimelineRowUi.Endpoint("14:26", "Tu ubicación", destination = false, above = null, below = TransitRailUi.WALK),
                TransitTimelineRowUi.Walk("A pie · 3 min · 210 m"),
                TransitTimelineRowUi.Stop(
                    time = "14:29", name = "Westbahnhof", colorArgb = u6.colorArgb, above = TransitRailUi.WALK, below = u6Rail,
                    line = lineUi(u6), toward = "hacia Siebenhirten", platform = "Andén 2",
                ),
                TransitTimelineRowUi.Ride(
                    colorArgb = u6.colorArgb,
                    stopsLabel = "3 paradas · 4 min",
                    intermediate = listOf(
                        com.nothingmaps.core.ui.model.TransitIntermediateStopUi("14:30", "Gumpendorfer Straße"),
                        com.nothingmaps.core.ui.model.TransitIntermediateStopUi("14:32", "Längenfeldgasse"),
                    ),
                    alerts = emptyList(),
                    above = u6Rail,
                    below = u6Rail,
                ),
                TransitTimelineRowUi.Stop(
                    time = "14:33", name = "Bahnhof Meidling", colorArgb = u6.colorArgb, above = u6Rail, below = TransitRailUi.WALK,
                    platform = "Andén 1",
                ),
                TransitTimelineRowUi.Walk("A pie · 5 min · 350 m"),
                TransitTimelineRowUi.Endpoint("14:38", "Meidlinger Markt", destination = true, above = TransitRailUi.WALK, below = null),
            ),
            rows,
        )
    }

    @Test
    fun detalle_con_transbordos_en_la_misma_parada_y_a_pie() {
        val rows = mapper.detail(TransitFixtures.vienaBratislava(), "Tu ubicación", "Hodžovo námestie").rows
        val notes = rows.filter { it is TransitTimelineRowUi.Transfer || it is TransitTimelineRowUi.Walk }.map {
            when (it) {
                is TransitTimelineRowUi.Transfer -> it.text
                is TransitTimelineRowUi.Walk -> it.text
                else -> error("")
            }
        }
        assertEquals(
            listOf(
                "A pie · 6 min · 420 m",
                "Transbordo · espera 7 min",
                "Transbordo · A pie · 4 min · 280 m",
                "A pie · 2 min · 120 m",
            ),
            notes,
        )
        val boardings = rows.filterIsInstance<TransitTimelineRowUi.Stop>().filter { it.line != null }
        assertEquals(listOf("U3", "FlixBus 911", "83"), boardings.map { it.line?.name })
        assertEquals("hacia Bratislava (Airport)", boardings[1].toward)
        assertNull(boardings[1].platform)
        // La hora de Bratislava, con su zona.
        assertEquals("16:12", boardings[2].time)
        assertEquals("Andén A", boardings[2].platform)
    }

    @Test
    fun avisos_de_la_empresa_en_el_detalle_y_en_la_opcion() {
        val base = TransitFixtures.urbana()
        val conAviso = TransitItinerary(
            base.legs.map { leg ->
                if (leg is com.nothingmaps.core.model.RideLeg) leg.copy(alerts = listOf("Horario modificado por obras")) else leg
            },
        )
        assertTrue(mapper.option(conAviso).hasAlerts)
        val ride = mapper.detail(conAviso, "A", "B").rows.filterIsInstance<TransitTimelineRowUi.Ride>().single()
        assertEquals(listOf("Horario modificado por obras"), ride.alerts)
    }

    @Test
    fun en_el_mapa_cada_vehiculo_con_su_color_y_a_pie_punteado() {
        val routes = mapper.mapRoutes(TransitFixtures.urbana())
        assertEquals(listOf(TravelMode.PIE, TravelMode.COCHE, TravelMode.PIE), routes.map { it.mode })
        assertEquals(listOf(null, 0xFF9D6830.toInt(), null), routes.map { it.lineColorArgb })
        assertTrue(routes.all { it.role == RouteRole.PRINCIPAL && it.bubble == null })
        assertEquals(routes.size, routes.map { it.id }.toSet().size)

        val sinColor = TransitItinerary(
            listOf(ride(rex, "Bratislava hl.st.", stop("Wien Hauptbahnhof", TransitFixtures.hauptbahnhof), stop("Bratislava hl.st.", TransitFixtures.bratislavaCentro), "2026-12-27T14:16:00Z", "2026-12-27T15:22:00Z")),
        )
        assertEquals(listOf(TransitUiMapper.NO_COLOR_ARGB), mapper.mapRoutes(sinColor).map { it.lineColorArgb })
    }

    @Test
    fun id_igual_para_la_misma_salida_y_distinto_para_otra() {
        assertEquals(mapper.id(TransitFixtures.urbana()), mapper.id(TransitFixtures.urbana()))
        assertFalse(mapper.id(TransitFixtures.urbana(startMin = 26)) == mapper.id(TransitFixtures.urbana(startMin = 36)))
    }

    @Test
    fun solo_a_pie_sin_vehiculos() {
        val origen = stop("Origen", LatLng(48.2000, 16.3700), zone = null)
        val destino = stop("Destino", LatLng(48.2080, 16.3730), zone = null)
        val andando = TransitItinerary(
            listOf(TransitFixtures.walk(origen, destino, "2026-12-27T13:00:00Z", "2026-12-27T13:14:00Z", 900.0)),
        )
        val o = mapper.option(andando)
        assertEquals(listOf(TransitChainItemUi.Walk("14")), o.chain)
        assertNull(o.departure)
        assertEquals(TransitFixtures.ms("2026-12-27T13:00:00Z"), o.departureEpochMs)
        assertEquals("900 m a pie", o.walk)
        val rows = mapper.detail(andando, "Tu ubicación", "Stephansdom").rows
        // Los nombres genéricos «Origen»/«Destino» del proveedor no salen: los del planificador.
        assertEquals(
            listOf("Tu ubicación", "A pie · 14 min · 900 m", "Stephansdom"),
            rows.map {
                when (it) {
                    is TransitTimelineRowUi.Endpoint -> it.name
                    is TransitTimelineRowUi.Walk -> it.text
                    else -> error("fila inesperada $it")
                }
            },
        )
        assertEquals(listOf(TravelMode.PIE), mapper.mapRoutes(andando).map { it.mode })
    }

    @Test
    fun transbordo_sin_trazado_solo_minutos_y_en_el_mapa_unido_en_recto() {
        val base = TransitFixtures.vienaBratislava()
        // Como llega del proveedor: el transbordo a pie sin trazado y con la distancia en línea recta.
        val legs = base.legs.mapIndexed { i, leg ->
            if (i == 4) (leg as com.nothingmaps.core.model.WalkLeg).copy(geometry = emptyList()) else leg
        }
        val it = TransitItinerary(legs)
        val walks = mapper.detail(it, "A", "B").rows.filterIsInstance<TransitTimelineRowUi.Walk>().map { w -> w.text }
        assertTrue("Transbordo · A pie · 4 min" in walks, walks.toString())
        val route = mapper.mapRoutes(it).single { r -> r.id.endsWith("-4") }
        assertEquals(TravelMode.PIE, route.mode)
        assertEquals(listOf(legs[4].from.position, legs[4].to.position), route.geometry)
    }

    @Test
    fun linea_sin_color_gris_en_la_linea_de_tiempo() {
        val sinColor = TransitItinerary(
            listOf(ride(rex, null, stop("Wien Hauptbahnhof", TransitFixtures.hauptbahnhof), stop("Bratislava hl.st.", TransitFixtures.bratislavaCentro), "2026-12-27T14:16:00Z", "2026-12-27T15:22:00Z")),
        )
        val rows = mapper.detail(sinColor, "A", "B").rows
        val board = rows.filterIsInstance<TransitTimelineRowUi.Stop>().first()
        assertNull(board.colorArgb) // el componente lo pinta en g79
        assertNull(board.toward)
        assertNull(board.delay)
        assertTrue(rows.filterIsInstance<TransitTimelineRowUi.Ride>().single().alerts.isEmpty())
    }

    private fun lineUi(line: com.nothingmaps.core.model.TransitLine) =
        com.nothingmaps.core.ui.model.TransitLineUi(line.name, line.mode, line.colorArgb, line.textColorArgb)
}
