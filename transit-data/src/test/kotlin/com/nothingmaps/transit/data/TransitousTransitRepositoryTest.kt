package com.nothingmaps.transit.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitStopQuery
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** El repositorio entero contra un servidor falso dentro de OkHttp: parámetros, caché, plan B y errores. */
class TransitousTransitRepositoryTest {

    private val server = FakeTransitous()
    private var clock = Instant.parse("2026-12-27T13:30:00Z").toEpochMilli()
    private val repo = TransitousTransitRepository(server.api(), now = { clock }, language = { "es" })

    private val westbahnhof = LatLng(48.1966, 16.3378)
    private val hauptbahnhof = LatLng(48.1852, 16.3767)
    private val rennwegTram = TransitStopQuery(LatLng(48.19549, 16.38648), "Rennweg", PoiCategory.TRANVIA)

    private fun serve(vararg routes: Pair<String, String>) {
        val map = routes.toMap()
        server.handler = { path, _ -> map[path]?.let { 200 to Fixtures.text(it) } ?: (404 to Fixtures.text("error_unknown_feed.json")) }
    }

    // ---- plan ----

    @Test
    fun `plan manda solo coordenadas, hora e idioma con lo minimo y el User-Agent propio`() = runTest {
        serve("api/v6/plan" to "plan_viena_bratislava.json")
        val plan = repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof)).getOrThrow()
        assertEquals(5, plan.itineraries.size)

        val req = server.requests.single()
        val url = req.url
        assertEquals("api.transitous.org", url.host)
        assertEquals("48.196600,16.337800", url.queryParameter("fromPlace"))
        assertEquals("48.185200,16.376700", url.queryParameter("toPlace"))
        assertEquals("false", url.queryParameter("detailedTransfers"))
        assertEquals("5", url.queryParameter("numItineraries"))
        assertEquals("TRAM,SUBWAY,FERRY,BUS,COACH,RAIL,FUNICULAR,AERIAL_LIFT,OTHER", url.queryParameter("transitModes"))
        assertEquals("es", url.queryParameter("language"))
        assertNull(url.queryParameter("time"))        // null = ahora
        assertNull(url.queryParameter("arriveBy"))
        assertNull(url.queryParameter("pageCursor"))
        assertEquals(
            setOf("fromPlace", "toPlace", "numItineraries", "detailedTransfers", "transitModes", "language"),
            url.queryParameterNames,
        )
        val ua = req.header("User-Agent").orEmpty()
        assertTrue(ua.startsWith("NothingMaps/") && ua.contains("(+https://github.com/jesus953/nothing-maps)"), ua)
    }

    @Test
    fun `plan con hora de llegada y cursor`() = runTest {
        serve("api/v6/plan" to "plan_westbahnhof_hauptbahnhof.json")
        val t = Instant.parse("2026-12-28T08:00:00Z").toEpochMilli()
        repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof, timeEpochMs = t + 123, arriveBy = true, cursor = "LATER|1798378980"))
            .getOrThrow()
        val url = server.requests.single().url
        assertEquals("2026-12-28T08:00:00Z", url.queryParameter("time"))
        assertEquals("true", url.queryParameter("arriveBy"))
        assertEquals("LATER|1798378980", url.queryParameter("pageCursor"))
    }

    @Test
    fun `plan repetido en segundos sale de la cache y despues vuelve a la red`() = runTest {
        serve("api/v6/plan" to "plan_westbahnhof_hauptbahnhof.json")
        val request = TransitPlanRequest(westbahnhof, hauptbahnhof)
        val a = repo.plan(request).getOrThrow()
        clock += 10_000
        val b = repo.plan(request).getOrThrow()
        assertEquals(a, b)
        assertEquals(1, server.requests.size)
        clock += 31_000
        repo.plan(request).getOrThrow()
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `los nombres eslovacos llegan bien en UTF-8`() = runTest {
        serve("api/v6/plan" to "plan_viena_bratislava.json")
        val plan = repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof)).getOrThrow()
        val bus = plan.itineraries.first().rides.last()
        assertEquals("Hodžovo nám.", bus.to.name)
        assertEquals("Dopravný podnik Bratislava, a.s.", bus.line.agency)
    }

    @Test
    fun `zona sin cobertura es exito vacio`() = runTest {
        serve("api/v6/plan" to "plan_sin_cobertura.json")
        val plan = repo.plan(TransitPlanRequest(LatLng(25.0, 10.0), LatLng(25.05, 10.05)))
        assertTrue(plan.isSuccess)
        assertTrue(plan.getOrThrow().itineraries.isEmpty())
    }

    // ---- errores ----

    @Test
    fun `sin red es failure y no se reintenta`() = runTest {
        server.failure = UnknownHostException("api.transitous.org")
        val r = repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof))
        assertIs<UnknownHostException>(r.exceptionOrNull())
        assertEquals(1, server.requests.size)
        assertTrue(repo.linesAt(rennwegTram).isFailure)
        assertTrue(repo.departures(rennwegTram).isFailure)
    }

    @Test
    fun `red cortada se reintenta una vez y luego es failure`() = runTest {
        server.failure = IOException("conexión cortada")
        val r = repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof))
        assertIs<IOException>(r.exceptionOrNull())
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `servidor caido es failure y el fallo no se guarda en cache`() = runTest {
        server.handler = { _, _ -> 503 to """{"error":"overloaded"}""" }
        assertTrue(repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof)).isFailure)
        serve("api/v6/plan" to "plan_westbahnhof_hauptbahnhof.json")
        assertEquals(6, repo.plan(TransitPlanRequest(westbahnhof, hauptbahnhof)).getOrThrow().itineraries.size)
    }

    // ---- líneas ----

    @Test
    fun `lineas de una parada casan primero y luego piden por id, y la sesion las guarda`() = runTest {
        serve("api/v6/map/stops" to "map_stops_rennweg.json", "api/v6/stop" to "stop_rennweg.json")
        val lines = repo.linesAt(rennwegTram).getOrThrow()
        assertEquals(listOf("1", "71", "D", "O", "77A", "N71"), lines.map { it.name })
        assertEquals(listOf("api/v6/map/stops", "api/v6/stop"), server.paths())

        val box = server.requests[0].url
        val (minLat, minLon) = box.queryParameter("min")!!.split(',').map(String::toDouble)
        val (maxLat, maxLon) = box.queryParameter("max")!!.split(',').map(String::toDouble)
        assertTrue(minLat < 48.19549 && maxLat > 48.19549 && minLon < 16.38648 && maxLon > 16.38648)
        assertTrue((maxLat - minLat) * 111_320 in 150.0..170.0)   // ±80 m en una parada

        val stop = server.requests[1].url
        assertEquals("at-PTA-Eastern-Region-Flex-2027_at:49:1091:0:3", stop.queryParameter("stopId"))
        assertNull(stop.queryParameter("radius"))

        clock += 3_600_000
        assertEquals(lines, repo.linesAt(rennwegTram).getOrThrow())
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `id caducado (404) se repite por centro y radio`() = runTest {
        server.handler = { path, req ->
            when {
                path == "api/v6/map/stops" -> 200 to Fixtures.text("map_stops_rennweg.json")
                path == "api/v6/stop" && req.url.queryParameter("stopId") != null -> 404 to Fixtures.text("error_unknown_feed.json")
                path == "api/v6/stop" -> 200 to Fixtures.text("stop_rennweg.json")
                else -> 404 to "{}"
            }
        }
        val lines = repo.linesAt(rennwegTram).getOrThrow()
        assertEquals(6, lines.size)
        val last = server.requests.last().url
        assertNull(last.queryParameter("stopId"))
        assertEquals("35", last.queryParameter("radius"))
        assertEquals("true", last.queryParameter("exactRadius"))
        assertTrue(last.queryParameter("center")!!.startsWith("48.1955"))
    }

    @Test
    fun `parada sin candidata va al plan B y sin lineas es exito vacio`() = runTest {
        server.handler = { path, _ ->
            when (path) {
                "api/v6/map/stops" -> 200 to "[]"
                "api/v6/stop" -> 200 to """{"place":{"name":"center","lat":40.42,"lon":-3.70},"routes":[]}"""
                else -> 404 to "{}"
            }
        }
        val r = repo.linesAt(TransitStopQuery(LatLng(40.42, -3.70), "Gran Vía", PoiCategory.METRO))
        assertEquals(emptyList(), r.getOrThrow())
        val stop = server.requests.last().url
        assertEquals("150", stop.queryParameter("radius"))
        assertEquals("false", stop.queryParameter("exactRadius"))
    }

    @Test
    fun `un sitio que no es de transporte no va a la red`() = runTest {
        val q = TransitStopQuery(LatLng(48.2, 16.37), "Café Central", PoiCategory.CAFE)
        assertEquals(emptyList(), repo.linesAt(q).getOrThrow())
        assertEquals(emptyList(), repo.departures(q).getOrThrow())
        assertTrue(server.requests.isEmpty())
    }

    // ---- salidas ----

    @Test
    fun `salidas de una parada reutilizan el casado y caducan en segundos`() = runTest {
        serve(
            "api/v6/map/stops" to "map_stops_rennweg.json",
            "api/v6/stop" to "stop_rennweg.json",
            "api/v6/stoptimes" to "stoptimes_rennweg.json",
        )
        repo.linesAt(rennwegTram).getOrThrow()
        val d = repo.departures(rennwegTram, limit = 8).getOrThrow()
        assertEquals(8, d.size)
        val st = server.requests.last().url
        assertEquals("api/v6/stoptimes", st.encodedPath.removePrefix("/"))
        assertEquals("at-PTA-Eastern-Region-Flex-2027_at:49:1091:0:3", st.queryParameter("stopId"))
        assertEquals("14", st.queryParameter("n"))
        assertEquals("false", st.queryParameter("withAlerts"))
        assertNull(st.queryParameter("mode"))   // parada suelta: sin filtro de modo
        assertEquals(3, server.requests.size)

        clock += 5_000
        repo.departures(rennwegTram, limit = 8).getOrThrow()
        assertEquals(3, server.requests.size)
        clock += 30_000
        repo.departures(rennwegTram, limit = 8).getOrThrow()
        assertEquals(4, server.requests.size)   // sin volver a casar: solo stoptimes
    }

    @Test
    fun `en una estacion de tren se piden solo trenes`() = runTest {
        serve("api/v6/map/stops" to "map_stops_westbahnhof.json", "api/v6/stoptimes" to "stoptimes_westbahnhof.json")
        val q = TransitStopQuery(LatLng(48.1966, 16.3368), "Wien Westbahnhof", PoiCategory.TREN)
        val d = repo.departures(q).getOrThrow()
        assertEquals(12, d.size)
        val st = server.requests.last().url
        assertEquals("at-Railway-Current-Reference-Data-2027_Pat:49:1468", st.queryParameter("stopId"))
        assertEquals("HIGHSPEED_RAIL,LONG_DISTANCE,NIGHT_RAIL,REGIONAL_RAIL,SUBURBAN", st.queryParameter("mode"))
        assertEquals("es", st.queryParameter("language"))
    }

    @Test
    fun `metro de Lisboa casa la estacion y da sus salidas`() = runTest {
        serve(
            "api/v6/map/stops" to "map_stops_lisboa_baixa.json",
            "api/v6/stop" to "stop_lisboa_baixa_chiado.json",
            "api/v6/stoptimes" to "stoptimes_lisboa_baixa_chiado.json",
        )
        val q = TransitStopQuery(LatLng(38.7106, -9.1394), "Baixa-Chiado", PoiCategory.METRO)
        assertEquals(listOf("Az", "Vd"), repo.linesAt(q).getOrThrow().map { it.name })
        val d = repo.departures(q, limit = 5).getOrThrow()
        assertEquals(5, d.size)
        assertEquals("Europe/Lisbon", d.first().zoneId)
        assertEquals("pt-Metro-Lisboa_BC", server.requests.last().url.queryParameter("stopId"))
        assertEquals("SUBWAY", server.requests.last().url.queryParameter("mode"))
    }
}
