package com.nothingmaps.transit.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitStopQuery
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Casado de la parada, líneas agrupadas y salidas, con respuestas grabadas de Viena y Lisboa. */
class StopsAndDeparturesTest {

    private fun candidates(name: String) = TransitStopMatcher.candidates(Fixtures.read(name))
    private fun q(lat: Double, lon: Double, name: String?, c: PoiCategory) = TransitStopQuery(LatLng(lat, lon), name, c)

    // ---- map/stops: duplicados entre feeds ----

    @Test
    fun `map stops quita la misma parada de los dos feeds y se queda con el nuevo`() {
        val raw = Fixtures.read<List<MotisPlace>>("map_stops_rennweg.json")
        assertEquals(10, raw.size)
        val c = TransitStopMatcher.candidates(raw)
        assertEquals(5, c.size)
        assertTrue(c.all { it.stopId.startsWith("at-PTA-Eastern-Region-Flex-2027_") }, c.map { it.stopId }.toString())
        assertEquals(setOf("0:3", "0:5", "0:7", "0:8", "0:10"), c.map { it.stopId.substringAfter(":1091:") }.toSet())
    }

    // ---- casado de paradas sueltas ----

    @Test
    fun `parada de autobus en Rennweg casa con su anden de autobus`() {
        val m = assertIs<StopMatch.ById>(
            TransitStopMatcher.match(q(48.19511728, 16.38666317, "Rennweg", PoiCategory.BUS), candidates("map_stops_rennweg.json")),
        )
        assertEquals("at-PTA-Eastern-Region-Flex-2027_at:49:1091:0:8", m.stopId)
        assertFalse(m.isStation)
    }

    @Test
    fun `parada de tranvia en Rennweg casa con el anden de tranvia mas cercano`() {
        val m = assertIs<StopMatch.ById>(
            TransitStopMatcher.match(q(48.19549, 16.38648, "Rennweg", PoiCategory.TRANVIA), candidates("map_stops_rennweg.json")),
        )
        assertEquals("at-PTA-Eastern-Region-Flex-2027_at:49:1091:0:3", m.stopId)
    }

    @Test
    fun `las dos aceras con el mismo nombre gana la mas cercana`() {
        val list = candidates("map_stops_lisboa_baixa.json")
        // Pç. Comércio: 5501 y 5512 están a 11 m, una en cada lado.
        val a = assertIs<StopMatch.ById>(TransitStopMatcher.match(q(38.70836, -9.136355, "Praça do Comércio", PoiCategory.BUS), list))
        assertEquals("pt-Carris_5501", a.stopId)
        val b = assertIs<StopMatch.ById>(TransitStopMatcher.match(q(38.70826, -9.13633, "Praça do Comércio", PoiCategory.BUS), list))
        assertEquals("pt-Carris_5512", b.stopId)
    }

    @Test
    fun `el nombre desempata aunque no sea igual al del feed`() {
        val p = LatLng(36.838863, -2.460304)
        val list = listOf(
            StopCandidate("es-ALSA_1", null, "Federico Garcia Lorca. 47-Al", LatLng(36.8387, -2.460399), setOf("BUS")),   // ~20 m
            StopCandidate("es-ALSA_2", null, "Otra parada", LatLng(36.83875, -2.46020), setOf("BUS")),                    // ~16 m
        )
        val m = assertIs<StopMatch.ById>(TransitStopMatcher.match(TransitStopQuery(p, "Federico García Lorca, 47", PoiCategory.BUS), list))
        assertEquals("es-ALSA_1", m.stopId)
        assertTrue(TransitStopMatcher.similarity("Federico García Lorca, 47", "Federico Garcia Lorca. 47-Al") > 0.9)
    }

    @Test
    fun `parada con el mismo nombre pero lejos no casa y se va al plan B`() {
        val p = LatLng(36.838863, -2.460304)
        val far = listOf(StopCandidate("es-ALSA_1", null, "Federico Garcia Lorca", LatLng(36.8407, -2.460399), setOf("BUS")))   // ~200 m
        val m = assertIs<StopMatch.ByCenter>(TransitStopMatcher.match(TransitStopQuery(p, "Federico García Lorca", PoiCategory.BUS), far))
        assertEquals(35, m.radiusM)
        assertTrue(m.exactRadius)
        assertFalse(m.isStation)
    }

    // ---- casado de estaciones con andenes ----

    @Test
    fun `estacion de metro agrupa los andenes por su padre`() {
        val m = assertIs<StopMatch.ById>(
            TransitStopMatcher.match(q(38.7106, -9.1394, "Baixa-Chiado", PoiCategory.METRO), candidates("map_stops_lisboa_baixa.json")),
        )
        assertEquals("pt-Metro-Lisboa_BC", m.stopId)
        assertTrue(m.isStation)
    }

    @Test
    fun `Westbahnhof como metro y como tren casan con padres distintos`() {
        val list = candidates("map_stops_westbahnhof.json")
        val metro = assertIs<StopMatch.ById>(TransitStopMatcher.match(q(48.1963, 16.3389, "Westbahnhof", PoiCategory.METRO), list))
        assertEquals("at-PTA-Eastern-Region-Flex-2027_Pat:49:1468", metro.stopId)
        val tren = assertIs<StopMatch.ById>(TransitStopMatcher.match(q(48.1966, 16.3368, "Wien Westbahnhof", PoiCategory.TREN), list))
        assertEquals("at-Railway-Current-Reference-Data-2027_Pat:49:1468", tren.stopId)
    }

    @Test
    fun `estacion sin andenes de su modo va al plan B por radio`() {
        val m = assertIs<StopMatch.ByCenter>(
            TransitStopMatcher.match(q(38.7106, -9.1394, "Cais", PoiCategory.FERRY), candidates("map_stops_lisboa_baixa.json")),
        )
        assertEquals(150, m.radiusM)
        assertFalse(m.exactRadius)
    }

    @Test
    fun `las categorias de transporte son las de paradas y estaciones`() {
        assertEquals(TransitStopMatcher.Kind.PARADA, TransitStopMatcher.kind(PoiCategory.BUS))
        assertEquals(TransitStopMatcher.Kind.PARADA, TransitStopMatcher.kind(PoiCategory.TRANVIA))
        listOf(PoiCategory.METRO, PoiCategory.TREN, PoiCategory.FERRY, PoiCategory.TELEFERICO)
            .forEach { assertEquals(TransitStopMatcher.Kind.ESTACION, TransitStopMatcher.kind(it)) }
        assertNull(TransitStopMatcher.kind(PoiCategory.RESTAURANTE))
    }

    // ---- líneas ----

    @Test
    fun `lineas de Rennweg una por linea sin duplicados de feeds y ordenadas`() {
        val r = Fixtures.read<MotisStopResponse>("stop_rennweg.json")
        assertEquals(11, r.routes.size)   // las mismas líneas desde dos feeds (la D solo en uno)
        val tram = TransitMappers.lines(r, listOf(TransitMode.TRANVIA))
        assertEquals(listOf("1", "71", "D", "O", "77A", "N71"), tram.map { it.name })
        assertEquals(listOf(TransitMode.TRANVIA, TransitMode.TRANVIA, TransitMode.TRANVIA, TransitMode.TRANVIA, TransitMode.BUS, TransitMode.BUS), tram.map { it.mode })
        val bus = TransitMappers.lines(r, listOf(TransitMode.BUS, TransitMode.AUTOCAR))
        assertEquals(listOf("77A", "N71", "1", "71", "D", "O"), bus.map { it.name })
    }

    @Test
    fun `en una estacion de tren los trenes se agrupan por categoria y no por numero`() {
        val lines = TransitMappers.lines(Fixtures.read("stop_westbahnhof.json"), listOf(TransitMode.TREN))
        val names = lines.map { it.name }
        assertEquals(names.size, names.toSet().size, names.toString())
        assertTrue(names.containsAll(listOf("REX", "CJX", "WB", "EC", "IC", "Ex", "D", "S50", "U3", "U6", "18")), names.toString())
        assertTrue(names.none { Regex("^(REX|CJX|WB|EC|Ex) \\d+$").matches(it) }, names.toString())
        assertFalse("N54" in names)   // ruta a demanda (ODM): fuera
        // Primero los trenes, luego el metro, el tranvía y el autobús.
        val modes = lines.map { it.mode }.distinct()
        assertEquals(listOf(TransitMode.TREN, TransitMode.METRO, TransitMode.TRANVIA, TransitMode.BUS), modes)
        assertTrue(lines.size < 40, lines.size.toString())
    }

    @Test
    fun `lineas del metro de Lisboa con sus colores`() {
        val lines = TransitMappers.lines(Fixtures.read("stop_lisboa_baixa_chiado.json"), listOf(TransitMode.METRO))
        assertEquals(listOf("Az", "Vd"), lines.map { it.name })
        assertEquals(0xFF6699CC.toInt(), lines[0].colorArgb)
        assertEquals(0xFF000000.toInt(), lines[0].textColorArgb)
        assertEquals("Azul", lines[0].longName)
        assertEquals("Metropolitano de Lisboa, E.P.E.", lines[0].agency)
    }

    // ---- salidas ----

    @Test
    fun `salidas de Rennweg ordenadas por hora`() {
        val d = TransitMappers.departures(Fixtures.read("stoptimes_rennweg.json"))
        assertEquals(12, d.size)
        assertEquals(d.sortedBy { it.time.epochMs }, d)
        assertEquals(Instant.parse("2026-12-27T13:34:00Z").toEpochMilli(), d.first().time.epochMs)
        assertEquals("71", d.first().line.name)   // a la misma hora que la O: orden natural
        assertEquals("Wien Schottenring", d.first().headsign)
        assertEquals("Wien Rennweg", d.first().stopName)
        assertEquals("Europe/Vienna", d.first().zoneId)
        assertFalse(d.first().time.realTime)
        assertEquals(setOf(TransitMode.TRANVIA, TransitMode.BUS), d.map { it.line.mode }.toSet())
    }

    @Test
    fun `el mismo viaje por dos feeds sale una sola vez`() {
        val r = Fixtures.read<MotisStopTimesResponse>("stoptimes_rennweg.json")
        val copies = r.stopTimes.map { st ->
            st.copy(place = st.place.copy(stopId = st.place.stopId?.replace("Flex-2027", "Flex-2026")))
        }
        val d = TransitMappers.departures(r.copy(stopTimes = r.stopTimes + copies))
        assertEquals(12, d.size)
    }

    @Test
    fun `la U6 a los dos lados en el mismo minuto no es un duplicado`() {
        val base = Fixtures.read<MotisStopTimesResponse>("stoptimes_rennweg.json").stopTimes.first()
        val a = base.copy(displayName = "U6", routeShortName = "U6", mode = "SUBWAY", headsign = "Wien Siebenhirten")
        val b = a.copy(headsign = "Wien Floridsdorf")
        assertEquals(2, TransitMappers.departures(MotisStopTimesResponse(listOf(a, b))).size)
    }

    @Test
    fun `solo salidas, no llegadas finales, y con tiempo real cuando lo hay`() {
        val r = Fixtures.read<MotisStopTimesResponse>("stoptimes_rennweg.json")
        val first = r.stopTimes[0]
        val arrivalOnly = first.copy(pickupDropoffType = "NOT_ALLOWED")
        val noDeparture = r.stopTimes[1].copy(place = r.stopTimes[1].place.copy(departure = null, scheduledDeparture = null))
        val late = r.stopTimes[2].copy(
            realTime = true,
            place = r.stopTimes[2].place.copy(departure = "2026-12-27T13:40:00Z", departureTimestampReason = "PREDICTED"),
        )
        val d = TransitMappers.departures(r.copy(stopTimes = listOf(arrivalOnly, noDeparture, late) + r.stopTimes.drop(3)))
        assertEquals(10, d.size)
        val rt = d.single { it.time.realTime }
        assertEquals(2, rt.time.delayMin)
        assertEquals(Instant.parse("2026-12-27T13:38:00Z").toEpochMilli(), rt.time.scheduledEpochMs)
    }

    @Test
    fun `salidas del metro de Lisboa con zona y color`() {
        val d = TransitMappers.departures(Fixtures.read("stoptimes_lisboa_baixa_chiado.json"))
        assertEquals(12, d.size)
        val first = d.first()
        assertEquals("Az", first.line.name)
        assertEquals(0xFF6699CC.toInt(), first.line.colorArgb)
        assertEquals("Reboleira", first.headsign)
        assertEquals("Baixa / Chiado", first.stopName)
        assertEquals("Europe/Lisbon", first.zoneId)
    }
}
