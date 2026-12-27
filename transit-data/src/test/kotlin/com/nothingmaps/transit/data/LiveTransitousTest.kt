package com.nothingmaps.transit.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TransitPlanRequest
import com.nothingmaps.core.model.TransitStopQuery
import com.nothingmaps.transit.data.di.TransitModule
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.Assume.assumeTrue
import org.junit.Before
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Prueba MANUAL contra el Transitous real (red). No corre por defecto: solo con la variable de entorno
 * `TRANSIT_LIVE=1`. Pocas peticiones, solo estaciones públicas y un User-Agent genérico de pruebas.
 *
 *   TRANSIT_LIVE=1 gw.sh :transit-data:testDebugUnitTest --tests '*LiveTransitousTest*'
 */
class LiveTransitousTest {

    private lateinit var repo: TransitousTransitRepository

    @Before
    fun setUp() {
        assumeTrue("Solo con TRANSIT_LIVE=1", System.getenv("TRANSIT_LIVE") == "1")
        val genericUa = Interceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", "NothingMapsDevTest/0.1").build()) }
        repo = TransitousTransitRepository(TransitModule.buildApi(TransitModule.buildClient(genericUa)), System::currentTimeMillis, { "es" })
    }

    @Test
    fun `en vivo, Viena y Lisboa`() = runBlocking {
        val westbahnhof = TransitStopQuery(LatLng(48.1963, 16.3389), "Westbahnhof", PoiCategory.METRO)
        val lines = repo.linesAt(westbahnhof).getOrThrow()
        println("Westbahnhof (metro): " + lines.joinToString { "${it.name}/${it.mode}" })
        assertTrue(lines.any { it.name == "U3" } && lines.any { it.name == "U6" })

        val rennweg = TransitStopQuery(LatLng(48.19549, 16.38648), "Rennweg", PoiCategory.TRANVIA)
        val deps = repo.departures(rennweg, 6).getOrThrow()
        println("Rennweg: " + deps.joinToString { "${it.line.name}→${it.headsign} ${com.nothingmaps.core.domain.transit.TransitText.clock(it.time.epochMs, it.zoneId)}" })
        assertTrue(deps.isNotEmpty())

        val plan = repo.plan(TransitPlanRequest(LatLng(48.2082, 16.3738), LatLng(48.1486, 17.1077))).getOrThrow()
        println("Viena→Bratislava: " + plan.itineraries.joinToString(" | ") { it.rides.joinToString(" + ") { r -> r.line.name } + " (${it.durationMin} min)" })
        assertTrue(plan.itineraries.isNotEmpty())

        val baixa = TransitStopQuery(LatLng(38.7106, -9.1394), "Baixa-Chiado", PoiCategory.METRO)
        val lisboa = repo.departures(baixa, 4).getOrThrow()
        println("Baixa-Chiado: " + lisboa.joinToString { "${it.line.name}→${it.headsign}" })
        assertTrue(lisboa.isNotEmpty())
    }
}
