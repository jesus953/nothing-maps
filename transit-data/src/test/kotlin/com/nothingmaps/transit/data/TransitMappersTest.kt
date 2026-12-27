package com.nothingmaps.transit.data

import com.nothingmaps.core.domain.Polyline6
import com.nothingmaps.core.domain.transit.TransitText
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RideLeg
import com.nothingmaps.core.model.TransitLine
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.WalkLeg
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransitMappersTest {

    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    // ---- modos ----

    @Test
    fun `los modos de MOTIS caen en los propios`() {
        val expected = mapOf(
            "SUBWAY" to TransitMode.METRO,
            "RAIL" to TransitMode.TREN, "REGIONAL_RAIL" to TransitMode.TREN, "SUBURBAN" to TransitMode.TREN,
            "LONG_DISTANCE" to TransitMode.TREN, "HIGHSPEED_RAIL" to TransitMode.TREN, "NIGHT_RAIL" to TransitMode.TREN,
            "TRAM" to TransitMode.TRANVIA, "BUS" to TransitMode.BUS, "COACH" to TransitMode.AUTOCAR,
            "FERRY" to TransitMode.FERRY, "AERIAL_LIFT" to TransitMode.TELEFERICO, "FUNICULAR" to TransitMode.TELEFERICO,
            "AIRPLANE" to TransitMode.OTRO, "OTHER" to TransitMode.OTRO, "ALGO_NUEVO" to TransitMode.OTRO,
        )
        expected.forEach { (motis, mine) -> assertEquals(mine, TransitMappers.mode(motis), motis) }
        listOf("WALK", "BIKE", "CAR", "RENTAL", "ODM", "RIDE_SHARING", "FLEX").forEach { assertNull(TransitMappers.mode(it), it) }
    }

    // ---- nombres de línea ----

    @Test
    fun `el nombre de la linea quita el prefijo de la empresa`() {
        assertEquals("L7", TransitMappers.lineName(null, "ALSA - L7", "L7. P.Redondas-C.Grande", null, "ALSA", TransitMode.BUS))
        // Sin separador detrás del nombre de la empresa no se toca: «FlixBus 911» es el nombre de la línea.
        assertEquals("FlixBus 911", TransitMappers.lineName("FlixBus 911", "FlixBus 911", "", "", "FlixBus-eu", TransitMode.AUTOCAR))
        assertEquals("Metro 1", TransitMappers.lineName("Metro 1", "", "", "", "Metro", TransitMode.METRO))
        // displayName manda sobre routeShortName.
        assertEquals("REX 2522", TransitMappers.lineName("REX 2522", "REX", "", "REX 2522", "ÖBB", TransitMode.TREN))
    }

    @Test
    fun `sin nombre corto se usa el largo recortado y si no el del modo`() {
        assertEquals("Azul", TransitMappers.lineName("", "", "  Azul  ", "", "Metro", TransitMode.METRO))
        val long = TransitMappers.lineName("", "", "EC AVALA/BARTÓK BÉLA/IVO ANDRIĆ/LISZT FERENC", "", "MÁV", TransitMode.TREN)
        assertTrue(long.endsWith("…") && long.length <= 19, long)
        assertEquals("S 20140", TransitMappers.lineName("", "", "", "S 20140", "", TransitMode.TREN))
        assertEquals("Autobús", TransitMappers.lineName(null, null, null, null, null, TransitMode.BUS))
    }

    // ---- colores ----

    @Test
    fun `colores hex a ARGB opaco y null si no valen`() {
        assertEquals(0xFF9D6830.toInt(), TransitMappers.color("9d6830"))
        assertEquals(0xFFFFFFFF.toInt(), TransitMappers.color("#FFFFFF"))
        assertEquals(0xFF000000.toInt(), TransitMappers.color("000000"))
        listOf(null, "", "fff", "12345", "1234567", "zzzzzz").forEach { assertNull(TransitMappers.color(it), it.toString()) }
    }

    @Test
    fun `sin color de fondo no se da color de texto`() {
        val l = TransitMappers.line("5", "5", "", "", "Wiener Linien", TransitMode.TRANVIA, null, "000000")
        assertNull(l.colorArgb)
        assertNull(l.textColorArgb)
        val u6 = TransitMappers.line("U6", "U6", "Siebenhirten - Floridsdorf", "", "Wiener Linien", TransitMode.METRO, "9d6830", "ffffff")
        assertEquals(0xFF9D6830.toInt(), u6.colorArgb)
        assertEquals(0xFFFFFFFF.toInt(), u6.textColorArgb)
    }

    // ---- horas y trazado ----

    @Test
    fun `horas ISO a epoch con real, programada y tiempo real`() {
        assertEquals(ms("2026-12-27T13:34:00Z"), TransitMappers.epochMs("2026-12-27T13:34:00Z"))
        assertEquals(ms("2026-12-27T13:34:00Z"), TransitMappers.epochMs("2026-12-27T14:34:00+01:00"))
        assertNull(TransitMappers.epochMs("ayer"))
        val t = assertNotNull(TransitMappers.time("2026-12-27T13:37:00Z", "2026-12-27T13:34:00Z", "PREDICTED"))
        assertTrue(t.realTime)
        assertEquals(3, t.delayMin)
        val sched = assertNotNull(TransitMappers.time("2026-12-27T13:34:00Z", "2026-12-27T13:34:00Z", "NO_RT_DATA"))
        assertEquals(false, sched.realTime)
        assertNull(TransitMappers.time(null, null, null))
    }

    @Test
    fun `la polyline de MOTIS v6 es de precision 6`() {
        val encoded = Polyline6.encode(listOf(LatLng(48.196841, 16.339295), LatLng(48.18454, 16.378372)))
        assertEquals(Polyline6.decode(encoded), TransitMappers.decodePolyline(encoded, 6))
        // Cadena cortada: se queda con lo leído, sin reventar.
        assertEquals(1, TransitMappers.decodePolyline(encoded.dropLast(2), 6).size)
    }

    @Test
    fun `orden natural de lineas`() {
        val names = listOf("12", "U2", "2", "N71", "U12", "D", "71", "O", "1")
        assertEquals(listOf("1", "2", "12", "71", "D", "N71", "O", "U2", "U12"), names.sortedWith(TransitMappers::naturalCompare))
    }

    // ---- plan urbano (Westbahnhof → Hauptbahnhof) ----

    @Test
    fun `plan urbano de Viena con metro, tranvia y tren`() {
        val plan = TransitMappers.plan(Fixtures.read("plan_westbahnhof_hauptbahnhof.json"))
        assertEquals(6, plan.itineraries.size)
        assertEquals("LATER|1798378980", plan.laterCursor)
        assertEquals("EARLIER|1798378080", plan.earlierCursor)

        val first = plan.itineraries.first()
        assertEquals(5, first.legs.size)
        assertEquals(1, first.transfers)
        assertEquals(ms("2026-12-27T13:28:00Z"), first.startMs)
        assertEquals(21, first.durationMin)

        val walk = first.legs[0] as WalkLeg
        assertEquals("Origen", walk.from.name)
        assertEquals("Wien Westbahnhof", walk.to.name)
        assertEquals(208.0, walk.distanceM)
        assertEquals(46, walk.geometry.size)

        val u6 = first.legs[1] as RideLeg
        assertEquals(TransitLine("U6", TransitMode.METRO, 0xFF9D6830.toInt(), 0xFFFFFFFF.toInt(), "Wiener Linien GmbH & Co KG", "Siebenhirten - Floridsdorf"), u6.line)
        assertEquals("Wien Siebenhirten", u6.headsign)
        assertEquals("2", u6.from.track)
        assertEquals("Europe/Vienna", u6.from.zoneId)
        assertEquals("14:31", TransitText.clock(u6.startMs, u6.from.zoneId))
        assertEquals(ms("2026-12-27T13:31:00Z"), u6.from.departure?.epochMs)
        assertEquals(ms("2026-12-27T13:37:00Z"), u6.to.arrival?.epochMs)
        assertEquals(listOf("Wien Gumpendorfer Straße", "Wien Längenfeldgasse", "Wien Niederhofstraße"), u6.intermediateStops.map { it.name })
        assertEquals(129, u6.geometry.size)
        assertEquals(false, u6.realTime)
        assertEquals(false, u6.cancelled)
        // La traza empieza junto al andén de subida (precisión 6 bien leída).
        assertTrue(TransitMappers.haversineM(u6.geometry.first(), u6.from.position) < 50.0)

        val s2 = first.legs[3] as RideLeg
        assertEquals(TransitMode.TREN, s2.line.mode)
        assertEquals("S2", s2.line.name)
        assertNull(s2.line.colorArgb)
        assertTrue(s2.line.longName!!.contains("Mödling"), s2.line.longName)   // UTF-8
        assertEquals("Destino", (first.legs.last() as WalkLeg).to.name)

        val tram = plan.itineraries[1].rides.single()
        assertEquals(TransitLine("18", TransitMode.TRANVIA, null, null, "Wiener Linien GmbH & Co KG", "Burggasse/Stadthalle - Stadion"), tram.line)
        assertEquals("A", tram.from.track)
        assertEquals(8, tram.intermediateStops.size)
    }

    // ---- Viena → Bratislava ----

    @Test
    fun `plan Viena a Bratislava con metro, FlixBus, tren y buses de Bratislava`() {
        val plan = TransitMappers.plan(Fixtures.read("plan_viena_bratislava.json"))
        assertEquals(5, plan.itineraries.size)

        val first = plan.itineraries.first()
        assertEquals(listOf("U3", "FlixBus 911", "901", "83"), first.rides.map { it.line.name })
        assertEquals(listOf(TransitMode.METRO, TransitMode.AUTOCAR, TransitMode.BUS, TransitMode.BUS), first.rides.map { it.line.mode })
        assertEquals(3, first.transfers)

        val flix = first.rides[1]
        assertEquals(0xFF73D700.toInt(), flix.line.colorArgb)
        assertEquals(0xFF000000.toInt(), flix.line.textColorArgb)
        assertEquals("Vienna Erdberg (Busterminal VIB)", flix.from.name)
        assertEquals("Bratislava (Einsteinova)", flix.to.name)
        assertNull(flix.from.track)

        val bus83 = first.rides[3]
        assertEquals("Dopravný podnik Bratislava, a.s.", bus83.line.agency)
        assertEquals("Hodžovo nám.", bus83.to.name)
        // Bratislava viene con la zona del feed («Europe/Prague», misma hora que Bratislava).
        assertEquals("Europe/Prague", bus83.to.zoneId)
        assertEquals("16:20", TransitText.clock(bus83.endMs, bus83.to.zoneId))

        // Transbordo sin trazado (detailedTransfers=false): geometría vacía y distancia estimada en línea recta.
        val transfer = first.legs[2] as WalkLeg
        assertTrue(transfer.geometry.isEmpty())
        assertTrue(transfer.distanceM in 40.0..90.0, transfer.distanceM.toString())

        val rail = plan.itineraries[1].rides.first { it.line.name == "REX 2522" }
        assertEquals(TransitMode.TREN, rail.line.mode)
        assertEquals("11", rail.from.track)
        assertEquals("Bratislava hl.st.", rail.headsign)
        assertEquals(7, rail.intermediateStops.size)
        assertEquals(1189, rail.geometry.size)
    }

    @Test
    fun `zona sin cobertura da plan vacio`() {
        val plan = TransitMappers.plan(Fixtures.read("plan_sin_cobertura.json"))
        assertTrue(plan.itineraries.isEmpty())
        // MOTIS da cursores aunque no haya nada (en el Sáhara también): se pasan tal cual.
        assertEquals("LATER|1798378920", plan.laterCursor)
    }

    @Test
    fun `una ruta con un tramo en bici se descarta`() {
        val text = Fixtures.text("plan_westbahnhof_hauptbahnhof.json")
        val r = Fixtures.json.decodeFromString<MotisPlanResponse>(text)
        val first = r.itineraries.first()
        val bike = first.copy(legs = first.legs.mapIndexed { i, l -> if (i == 0) l.copy(mode = "BIKE") else l })
        val plan = TransitMappers.plan(r.copy(itineraries = listOf(bike) + r.itineraries.drop(1)))
        assertEquals(5, plan.itineraries.size)
        assertEquals("18", plan.itineraries.first().rides.single().line.name)
    }

    @Test
    fun `sin transporte pero con ruta a pie se devuelve la de a pie`() {
        val r = Fixtures.read<MotisPlanResponse>("plan_westbahnhof_hauptbahnhof.json")
        val walkOnly = r.itineraries.first().copy(legs = listOf(r.itineraries.first().legs.first()))
        val plan = TransitMappers.plan(r.copy(itineraries = emptyList(), direct = listOf(walkOnly)))
        val only = plan.itineraries.single()
        assertTrue(only.rides.isEmpty())
        assertEquals("Origen", only.legs.single().from.name)
    }

    @Test
    fun `avisos en texto, sin repetidos ni vacios`() {
        val alerts = listOf(
            MotisAlert("Obras en la línea", "Horario modificado hasta el lunes"),
            MotisAlert("Obras en la línea", "Horario modificado hasta el lunes"),
            MotisAlert("", "Solo descripción"),
            MotisAlert("Solo cabecera", ""),
            MotisAlert("", ""),
        )
        assertEquals(
            listOf("Obras en la línea: Horario modificado hasta el lunes", "Solo descripción", "Solo cabecera"),
            TransitMappers.alerts(alerts),
        )
        val r = Fixtures.read<MotisPlanResponse>("plan_westbahnhof_hauptbahnhof.json")
        val leg = r.itineraries.first().legs[1].copy(alerts = alerts.take(1), cancelled = true)
        val ride = TransitMappers.leg(leg) as RideLeg
        assertEquals(listOf("Obras en la línea: Horario modificado hasta el lunes"), ride.alerts)
        assertTrue(ride.cancelled)
    }
}
