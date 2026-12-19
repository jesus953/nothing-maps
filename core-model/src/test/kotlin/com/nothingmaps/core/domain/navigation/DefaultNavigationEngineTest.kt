package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.model.AnnounceStage
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavigationEvent
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.RoutingException
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Los 8 escenarios de aceptación de T6.1 (docs/plan-esencial.md), sobre las fixtures reales de
 * Olmar/Nira (T3.2) y, cuando hace falta una geometría a medida (ida y vuelta, llegada por radio vs.
 * por tramo), una geometría sintética con las mismas utilidades ([RouteGeometry], [TraceSimulator]).
 *
 * El repositorio de rutas es [FakeRoutingRepository] (sin red); el `scope` del motor usa
 * [Dispatchers.Unconfined] para que el recálculo (una llamada `suspend` que no suspende de verdad en
 * los fakes) se resuelva de forma síncrona dentro de la misma llamada a `onFix`, y así los tests no
 * necesitan `runTest`.
 */
class DefaultNavigationEngineTest {

    private val speedCocheMps = 50_000.0 / 3_600.0
    private val speedPieMps = 4_800.0 / 3_600.0
    private val speedBiciMps = 15_000.0 / 3_600.0

    private fun harness(
        responder: (com.nothingmaps.core.model.RouteRequest) -> Result<List<Route>> = { Result.success(emptyList()) },
    ): Triple<DefaultNavigationEngine, MutableList<NavigationEvent>, FakeRoutingRepository> {
        val repo = FakeRoutingRepository(responder)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val engine = DefaultNavigationEngine(repo, scope)
        val recorded = mutableListOf<NavigationEvent>()
        scope.launch { engine.events.collect { recorded += it } }
        return Triple(engine, recorded, repo)
    }

    // ---- 1. Coche 50 km/h, ruido sigma 5 m ----

    @Test
    fun coche_50kmh_con_ruido_sin_desvios_avisos_en_orden_y_llegada_una_vez() {
        val route = loadValhallaFixtureRoute("olmar_nira_auto.json", TravelMode.COCHE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val fixes = simulator.fixes(speedMps = speedCocheMps, seed = 1L, noiseSigmaM = 5.0)
        val (engine, events, _) = harness()
        engine.start(route)

        var previousRemainingM = route.lengthM
        for (fix in fixes) {
            engine.onFix(fix)
            val remaining = engine.state.value.remainingM
            assertTrue(remaining <= previousRemainingM + 25.0, "remainingM crecio: $remaining > $previousRemainingM")
            previousRemainingM = remaining
        }

        assertTrue(events.none { it is NavigationEvent.OffRoute }, "ruido de 5 m no debe desviar (umbral coche 40 m)")
        assertEquals(1, events.count { it is NavigationEvent.Arrived })

        events.filterIsInstance<NavigationEvent.Announce>().groupBy { it.maneuverIndex }.forEach { (_, forManeuver) ->
            val stages = forManeuver.map { it.stage }
            assertEquals(stages.distinct(), stages, "cada umbral una vez por maniobra: $stages")
            assertEquals(stages.map { it.ordinal }.sorted(), stages.map { it.ordinal }, "orden LEJOS->CERCA->AHORA: $stages")
        }
    }

    // ---- 2. Coche, desvio lateral de 60 m (sostenido: 3 muestras; el brusco, en el otro test) ----

    @Test
    fun coche_desvio_lateral_60m_recalcula_en_el_tercer_fix_y_no_repite_avisos() {
        val route = loadValhallaFixtureRoute("olmar_urbano_auto.json", TravelMode.COCHE)
        val geometry = RouteGeometry(route.geometry)
        val simulator = TraceSimulator(geometry)
        val newRoute = route.copy(id = "rerouted-coche")

        val (engine, events, repo) = harness { Result.success(listOf(newRoute)) }
        engine.start(route)

        simulator.fixes(speedCocheMps, fromM = 0.0, toM = 60.0).forEach(engine::onFix)
        assertFalse(engine.state.value.offRoute)

        val approachLast = simulator.fixes(speedCocheMps, fromM = 0.0, toM = 60.0).last()
        val deviated = simulator.fixes(
            speedCocheMps,
            fromM = 60.0,
            toM = 60.0 + speedCocheMps * 6,
            lateralOffsetM = 60.0,
            startTimeMs = approachLast.timeMs + 1_000L,
        ).take(3)

        deviated.dropLast(1).forEach { fix ->
            engine.onFix(fix)
            assertFalse(engine.state.value.offRoute, "no deberia desviarse antes del 3er fix fuera")
        }
        val triggerFix = deviated.last()
        engine.onFix(triggerFix)

        // El recalculo del fake responder se resuelve en la misma llamada (Dispatchers.Unconfined): al volver
        // de onFix ya deberia haber una ruta nueva, así que se comprueba por los eventos, no por `offRoute`.
        assertEquals(1, events.count { it is NavigationEvent.OffRoute })
        assertEquals(1, repo.callCount)
        assertEquals(triggerFix.position, repo.lastRequest?.origin?.position, "el origen del recalculo es el ultimo fix")
        assertEquals(triggerFix.bearingDeg, repo.lastRequest?.headingDeg)
        assertEquals(route.destination.position, repo.lastRequest?.destination?.position)

        val rerouted = events.filterIsInstance<NavigationEvent.Rerouted>().single()
        assertEquals(newRoute.id, rerouted.route.id)
        assertEquals(newRoute.id, engine.state.value.route?.id)
        // La ruta nueva "olvida" los avisos ya dados: no hay dos Announce para la misma (maniobra, umbral).
        val seen = mutableSetOf<Pair<Int, AnnounceStage>>()
        events.filterIsInstance<NavigationEvent.Announce>().forEach {
            assertTrue(seen.add(it.maneuverIndex to it.stage), "aviso repetido: ${it.maneuverIndex} ${it.stage}")
        }
    }

    // ---- 3. Pie 4,8 km/h, sigma 8 m ----

    @Test
    fun pie_con_ruido_sin_desvio_no_recalcula() {
        val route = loadValhallaFixtureRoute("olmar_urbano_pedestrian.json", TravelMode.PIE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, repo) = harness()
        engine.start(route)

        simulator.fixes(speedPieMps, seed = 2L, noiseSigmaM = 8.0).forEach(engine::onFix)

        assertTrue(events.none { it is NavigationEvent.OffRoute })
        assertEquals(0, repo.callCount)
    }

    @Test
    fun pie_desvio_35m_durante_6s_recalcula() {
        val route = loadValhallaFixtureRoute("olmar_urbano_pedestrian.json", TravelMode.PIE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, _) = harness { Result.success(listOf(route.copy(id = "rerouted-pie"))) }
        engine.start(route)

        simulator.fixes(speedPieMps, fromM = 0.0, toM = speedPieMps * 6, lateralOffsetM = 35.0).forEach(engine::onFix)

        assertTrue(events.any { it is NavigationEvent.OffRoute }, "35 m supera el umbral de pie (25 m): deberia desviarse")
    }

    @Test
    fun pie_desvio_20m_durante_10s_no_recalcula() {
        val route = loadValhallaFixtureRoute("olmar_urbano_pedestrian.json", TravelMode.PIE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, repo) = harness()
        engine.start(route)

        simulator.fixes(speedPieMps, fromM = 0.0, toM = speedPieMps * 10, lateralOffsetM = 20.0).forEach(engine::onFix)

        assertFalse(engine.state.value.offRoute)
        assertTrue(events.none { it is NavigationEvent.OffRoute })
        assertEquals(0, repo.callCount)
    }

    // ---- 4. Bici 15 km/h ----

    @Test
    fun bici_avisos_a_120_y_15m_sin_lejos() {
        val route = loadValhallaFixtureRoute("olmar_urbano_bicycle.json", TravelMode.BICI)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, _) = harness()
        engine.start(route)

        simulator.fixes(speedBiciMps, seed = 3L, noiseSigmaM = 2.0).forEach(engine::onFix)

        val announces = events.filterIsInstance<NavigationEvent.Announce>()
        assertTrue(announces.isNotEmpty(), "deberia haber al menos un aviso en la ruta urbana")
        assertTrue(announces.none { it.stage == AnnounceStage.LEJOS }, "bici no tiene umbral LEJOS (D-12)")
        announces.forEach {
            val limit = if (it.stage == AnnounceStage.CERCA) 120.0 else 15.0
            assertTrue(it.distanceM <= limit, "aviso ${it.stage} a ${it.distanceM} m, limite $limit")
        }
    }

    @Test
    fun bici_desvio_50m_recalcula() {
        val route = loadValhallaFixtureRoute("olmar_urbano_bicycle.json", TravelMode.BICI)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, repo) = harness { Result.success(listOf(route.copy(id = "rerouted-bici"))) }
        engine.start(route)

        val deviated = simulator.fixes(speedBiciMps, fromM = 20.0, toM = 20.0 + speedBiciMps * 6, lateralOffsetM = 50.0).take(5)
        deviated.forEach(engine::onFix)

        // El fake responder resuelve el recalculo en la misma llamada (Dispatchers.Unconfined): se comprueba
        // por los eventos (OffRoute + Rerouted), no por `offRoute` (que ya se habra reiniciado con la ruta nueva).
        assertEquals(1, events.count { it is NavigationEvent.OffRoute })
        assertEquals(1, repo.callCount)
        assertEquals(1, events.count { it is NavigationEvent.Rerouted })
    }

    // ---- 5. Ida y vuelta por la misma calle ----

    /**
     * Geometria de ida y vuelta con tramos cortos (cada ~5 m, como una polyline real de Valhalla, no los 2 tramos
     * de 300 m de un test con solo 3 puntos) y el tramo de vuelta desplazado 2 m al este: una calle real nunca es
     * una recta matemáticamente perfecta (ruido de digitalización de OSM), y sin ese desplazamiento la ida y la
     * vuelta son exactamente la misma recta, con distancia perpendicular 0 a ambos tramos en todo punto: ninguna
     * heurística de continuidad puede distinguirlos ahí. Con 2 m de por medio sí hay un tramo más cercano.
     */
    private fun denseOutAndBack(a: LatLng, b: LatLng, stepM: Double = 5.0, returnOffsetM: Double = 15.0): List<LatLng> {
        val line = RouteGeometry(listOf(a, b))
        val forward = generateSequence(0.0) { it + stepM }.takeWhile { it < line.lengthM }.map(line::pointAt).toList() + b
        val back = forward.asReversed().drop(1).map { metersEast(it, returnOffsetM) }
        return forward + back
    }

    @Test
    fun ida_y_vuelta_no_salta_al_tramo_de_vuelta() {
        val a = LatLng(37.0000, -1.9000)
        val b = metersNorth(a, 300.0)
        val geometry = denseOutAndBack(a, b)
        val routeGeometry = RouteGeometry(geometry)
        val destination = Waypoint(metersEast(a, 1_000.0), "Lejos") // lejos: aquí no se prueba la llegada.
        val route = Route(
            id = "ida-y-vuelta",
            mode = TravelMode.PIE,
            origin = Waypoint(a, "Inicio"),
            destination = destination,
            geometry = geometry,
            lengthM = routeGeometry.lengthM,
            durationS = routeGeometry.lengthM / speedPieMps,
            legs = listOf(Leg(routeGeometry.lengthM, routeGeometry.lengthM / speedPieMps, 0..0)),
            maneuvers = listOf(arrivalManeuver(a, routeGeometry.lengthM)),
        )
        val simulator = TraceSimulator(routeGeometry)
        val (engine, _, _) = harness()
        engine.start(route)

        var previousTraveledM = 0.0
        simulator.fixes(speedPieMps, fromM = 0.0, toM = routeGeometry.lengthM - 1.0, seed = 4L, noiseSigmaM = 1.0).forEach { fix ->
            engine.onFix(fix)
            if (!engine.state.value.arrived) {
                val traveled = engine.state.value.traveledM
                assertTrue(traveled >= previousTraveledM - 5.0, "la proyeccion salto hacia atras: $traveled < $previousTraveledM")
                previousTraveledM = traveled
            }
        }
        val midpoint = routeGeometry.lengthM / 2
        assertTrue(previousTraveledM > midpoint, "deberia haber avanzado mas alla del punto de retorno ($midpoint), llego a $previousTraveledM")
    }

    // ---- 6. Hueco de GPS de 30 s ----

    @Test
    fun hueco_de_gps_30s_no_desvia_y_continua_al_volver() {
        val route = loadValhallaFixtureRoute("olmar_urbano_pedestrian.json", TravelMode.PIE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val (engine, events, _) = harness()
        engine.start(route)

        val fixes = simulator.fixes(speedPieMps, gapFromS = 10, gapToS = 39)
        val beforeGap = fixes.filter { it.timeMs < 10_000L }
        val afterGap = fixes.filter { it.timeMs >= 40_000L }

        beforeGap.forEach(engine::onFix)
        val traveledBeforeGap = engine.state.value.traveledM
        afterGap.forEach(engine::onFix)

        assertTrue(events.none { it is NavigationEvent.OffRoute }, "un hueco de senal no es un desvio")
        assertFalse(engine.state.value.offRoute)
        assertTrue(engine.state.value.traveledM > traveledBeforeGap, "deberia seguir avanzando al recuperar la senal")
    }

    // ---- 7. Recalculo sin red ----

    @Test
    fun recalculo_sin_red_falla_conserva_la_ruta_y_reintenta_pronto() {
        val route = loadValhallaFixtureRoute("olmar_urbano_pedestrian.json", TravelMode.PIE)
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        val newRoute = route.copy(id = "rerouted-tras-cooldown")
        var calls = 0
        val (engine, events, repo) = harness { _ ->
            calls++
            if (calls == 1) Result.failure(RoutingException(RoutingError.SinConexion)) else Result.success(listOf(newRoute))
        }
        engine.start(route)

        // 8 fixes desviados y consecutivos: el 4o dispara el intento que falla; 2 s despues (backoff, no el cooldown
        // entero), sin dejar de estar fuera de la ruta, se reintenta automaticamente y esta vez responde.
        simulator.fixes(speedPieMps, fromM = 0.0, toM = speedPieMps * 7, lateralOffsetM = 35.0).forEach(engine::onFix)

        assertEquals(2, repo.callCount)
        assertEquals(1, events.count { it is NavigationEvent.RerouteFailed })
        val failed = events.filterIsInstance<NavigationEvent.RerouteFailed>().single()
        assertEquals(RoutingError.SinConexion, failed.error)
        assertEquals(1, events.count { it is NavigationEvent.Rerouted })
        assertEquals(newRoute.id, engine.state.value.route?.id)
    }

    // ---- 8. Llegada por tramo (s > L - 15 m) y por radio (< 20 m) ----

    @Test
    fun llegada_por_radio_20m_sin_llegar_al_final_del_tramo() {
        val a = LatLng(37.0000, -1.9000)
        val b = metersNorth(a, 100.0)
        val geometry = listOf(a, b)
        val routeGeometry = RouteGeometry(geometry)
        val destination = Waypoint(routeGeometry.pointAt(70.0), "A 70 m")
        val route = Route(
            id = "llegada-radio",
            mode = TravelMode.PIE,
            origin = Waypoint(a, "Inicio"),
            destination = destination,
            geometry = geometry,
            lengthM = 100.0,
            durationS = 100.0 / speedPieMps,
            legs = listOf(Leg(100.0, 100.0 / speedPieMps, 0..0)),
            maneuvers = listOf(arrivalManeuver(b, 100.0)),
        )
        val (engine, events, _) = harness()
        engine.start(route)

        // A s=55 (L-15=85, aun lejos del final del tramo) la distancia al destino (s=70) es 15 m: < 20 m.
        engine.onFix(fixAt(routeGeometry, 55.0, timeMs = 0L))
        assertTrue(engine.state.value.arrived, "deberia llegar por radio aunque falten 45 m para el final del tramo")
        assertEquals(1, events.count { it is NavigationEvent.Arrived })
    }

    @Test
    fun llegada_por_tramo_s_mayor_que_l_menos_15m_lejos_del_destino() {
        val a = LatLng(37.0000, -1.9000)
        val b = metersNorth(a, 100.0)
        val geometry = listOf(a, b)
        val routeGeometry = RouteGeometry(geometry)
        // Destino desplazado 50 m al este del final del tramo: nunca queda a < 20 m, solo llega por tramo.
        val destination = Waypoint(metersEast(b, 50.0), "Junto al final")
        val route = Route(
            id = "llegada-tramo",
            mode = TravelMode.PIE,
            origin = Waypoint(a, "Inicio"),
            destination = destination,
            geometry = geometry,
            lengthM = 100.0,
            durationS = 100.0 / speedPieMps,
            legs = listOf(Leg(100.0, 100.0 / speedPieMps, 0..0)),
            maneuvers = listOf(arrivalManeuver(b, 100.0)),
        )
        val (engine, events, _) = harness()
        engine.start(route)

        engine.onFix(fixAt(routeGeometry, 80.0, timeMs = 0L))
        assertFalse(engine.state.value.arrived, "a 20 m del final (L-15=85) todavia no debe llegar")

        engine.onFix(fixAt(routeGeometry, 90.0, timeMs = 1_000L))
        assertTrue(engine.state.value.arrived, "s=90 > L-15=85: llegada por tramo")
        assertEquals(1, events.count { it is NavigationEvent.Arrived })
    }

    // ---- hilos y sesiones (revisión: respuesta tardía de Valhalla tras stop/start) ----

    @Test
    fun una_respuesta_de_recalculo_tardia_no_repone_la_ruta_tras_stop_y_start() {
        val a = LatLng(37.0000, -1.9000)
        val b = metersNorth(a, 2_000.0)
        val geometry = RouteGeometry(listOf(a, b))
        val route = syntheticRoute("original", listOf(a, b), 2_000.0)
        val stale = syntheticRoute("tardia", listOf(metersEast(a, 80.0), b), 2_000.0)
        val second = syntheticRoute("segunda", listOf(a, b), 2_000.0)
        val pending = kotlinx.coroutines.CompletableDeferred<Result<List<Route>>>()
        val repo = object : com.nothingmaps.core.model.RoutingRepository {
            override suspend fun routes(request: com.nothingmaps.core.model.RouteRequest) = pending.await()
            override suspend fun elevation(route: Route) = error("no usado")
            override suspend fun attributes(route: Route) = error("no usado")
            override suspend fun elevationFor(geometry: List<LatLng>) = error("no usado")
        }
        val engine = DefaultNavigationEngine(repo, CoroutineScope(Dispatchers.Unconfined))
        engine.start(route)

        // 6 fixes a 80 m de la ruta (umbral a pie 25 m, 5 muestras): dispara el recálculo, que queda pendiente.
        repeat(6) { i -> engine.onFix(fixAt(geometry, 100.0 + i, timeMs = i * 1_000L).copy(position = metersEast(geometry.pointAt(100.0 + i), 80.0))) }
        assertTrue(engine.state.value.recalculating)

        engine.stop()
        engine.start(second)
        pending.complete(Result.success(listOf(stale)))

        assertEquals("segunda", engine.state.value.route?.id)
        assertFalse(engine.state.value.recalculating)
    }

    @Test
    fun sobre_la_ruta_el_rumbo_es_el_de_la_ruta_aunque_el_fix_no_traiga_bearing() {
        val a = LatLng(37.0000, -1.9000)
        val b = metersEast(a, 500.0)   // tramo hacia el este: rumbo ~90
        val geometry = RouteGeometry(listOf(a, b))
        val (engine, _, _) = harness()
        engine.start(syntheticRoute("este", listOf(a, b), 500.0))

        engine.onFix(fixAt(geometry, 100.0, timeMs = 0L).copy(bearingDeg = null, speedMps = 0f))

        assertEquals(90f, engine.state.value.bearingDeg ?: -1f, 1f)
    }

    // ---- Recálculo rápido (coche): histéresis con desvío claro, ruido aislado y reintento con backoff ----

    private class CarRun(
        val route: Route,
        val simulator: TraceSimulator,
        val engine: DefaultNavigationEngine,
        val events: MutableList<NavigationEvent>,
        val repo: FakeRoutingRepository,
    )

    private fun carRun(
        routeFile: String = "olmar_urbano_auto.json",
        responder: (com.nothingmaps.core.model.RouteRequest) -> Result<List<Route>>,
    ): CarRun {
        val route = loadValhallaFixtureRoute(routeFile, TravelMode.COCHE)
        val (engine, events, repo) = harness(responder)
        engine.start(route)
        return CarRun(route, TraceSimulator(RouteGeometry(route.geometry)), engine, events, repo)
    }

    private fun carOk(file: String = "olmar_urbano_auto.json"): (com.nothingmaps.core.model.RouteRequest) -> Result<List<Route>> =
        { Result.success(listOf(loadValhallaFixtureRoute(file, TravelMode.COCHE).copy(id = "nueva"))) }

    @Test
    fun coche_desvio_brusco_de_120m_empieza_el_recalculo_en_la_segunda_muestra() {
        val run = carRun(responder = carOk())
        for (t in 0..4) run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * t, speedCocheMps, t * 1_000L))
        assertEquals(0, run.repo.callCount)

        // Se sale de golpe, 120 m al lado (> 2 x 40 m) con buena precisión: la 1.ª muestra no basta (un salto aislado
        // del GPS no debe recalcular), la 2.ª, 1 s después, sí.
        run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * 5, speedCocheMps, 5_000L, lateralOffsetM = 120.0))
        assertEquals(0, run.repo.callCount)
        assertTrue(run.events.none { it is NavigationEvent.OffRoute })
        run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * 6, speedCocheMps, 6_000L, lateralOffsetM = 120.0))
        assertEquals(1, run.repo.callCount, "el recálculo debe empezar con la 2.ª muestra (<= 2 s)")
        assertEquals(1, run.events.count { it is NavigationEvent.OffRoute })
        assertEquals("nueva", run.engine.state.value.route?.id)
    }

    @Test
    fun coche_desvio_moderado_de_60m_recalcula_con_3_muestras_no_con_2() {
        val run = carRun(responder = carOk())
        for (t in 0..4) run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * t, speedCocheMps, t * 1_000L))
        for (k in 0..1) {
            run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * (5 + k), speedCocheMps, (5 + k) * 1_000L, lateralOffsetM = 60.0))
        }
        assertEquals(0, run.repo.callCount, "60 m < 2 x 40 m: con 2 muestras todavía no")
        run.engine.onFix(run.simulator.fixAt(20.0 + speedCocheMps * 7, speedCocheMps, 7_000L, lateralOffsetM = 60.0))
        assertEquals(1, run.repo.callCount)
    }

    @Test
    fun coche_ruido_aislado_de_30_a_50m_o_precision_mala_no_recalcula() {
        val run = carRun("olmar_nira_auto.json") { Result.success(emptyList()) }
        val spikes = mapOf(
            10 to 45.0,                 // pico aislado
            20 to 40.5, 21 to 50.0,     // dos seguidos (< 3)
            30 to 30.0, 32 to 48.0,     // separados por una muestra buena
        )
        for (t in 0 until 60) {
            var fix = run.simulator.fixAt(100.0 + speedCocheMps * t, speedCocheMps, t * 1_000L, lateralOffsetM = spikes[t] ?: 0.0)
            // Dos fixes muy lejos pero con precisión pésima (túnel, edificios): no cuentan como desvío claro.
            if (t == 40 || t == 41) {
                fix = run.simulator.fixAt(100.0 + speedCocheMps * t, speedCocheMps, t * 1_000L, lateralOffsetM = 100.0).copy(accuracyM = 60f)
            }
            run.engine.onFix(fix)
            assertFalse(run.engine.state.value.offRoute, "t=$t no debería estar desviado")
        }
        assertEquals(0, run.repo.callCount)
        assertTrue(run.events.none { it is NavigationEvent.OffRoute })
    }

    @Test
    fun coche_un_salto_aislado_del_gps_de_150m_no_recalcula() {
        val run = carRun("olmar_nira_auto.json") { Result.success(emptyList()) }
        for (t in 0 until 20) {
            val lateral = if (t == 8) 150.0 else 0.0
            run.engine.onFix(run.simulator.fixAt(100.0 + speedCocheMps * t, speedCocheMps, t * 1_000L, lateralOffsetM = lateral))
        }
        assertEquals(0, run.repo.callCount)
        assertFalse(run.engine.state.value.offRoute)
    }

    @Test
    fun coche_vuelta_en_u_con_rumbo_opuesto_fuera_de_la_ruta_recalcula_en_la_segunda_muestra() {
        val run = carRun("olmar_nira_auto.json", carOk("olmar_nira_auto.json"))
        for (t in 0 until 5) run.engine.onFix(run.simulator.fixAt(100.0 + speedCocheMps * t, speedCocheMps, t * 1_000L))
        for (k in 0..1) {
            val clean = run.simulator.fixAt(100.0 + speedCocheMps * 5, speedCocheMps, (5 + k) * 1_000L, lateralOffsetM = 45.0)
            // 45 m al lado (< 80 m): solo el rumbo contrario al de la ruta lo delata como desvío claro.
            run.engine.onFix(clean.copy(bearingDeg = ((clean.bearingDeg ?: 0f) + 180f) % 360f))
            assertEquals(if (k == 0) 0 else 1, run.repo.callCount, "k=$k")
        }
    }

    @Test
    fun coche_45m_con_el_rumbo_de_la_ruta_solo_cuenta_como_muestra_normal() {
        val run = carRun("olmar_nira_auto.json") { Result.success(emptyList()) }
        for (t in 0 until 5) run.engine.onFix(run.simulator.fixAt(100.0 + speedCocheMps * t, speedCocheMps, t * 1_000L))
        for (k in 0..1) {
            run.engine.onFix(run.simulator.fixAt(100.0 + speedCocheMps * 5, speedCocheMps, (5 + k) * 1_000L, lateralOffsetM = 45.0))
        }
        assertEquals(0, run.repo.callCount)
    }

    @Test
    fun coche_fallo_de_red_reintenta_con_backoff_2s_4s_y_no_espera_el_cooldown() {
        val route = loadValhallaFixtureRoute("olmar_urbano_auto.json", TravelMode.COCHE)
        val calls = mutableListOf<Long>()   // tiempo del fix que dispara cada intento
        var now = 0L
        val (engine, events, repo) = harness { _ ->
            calls += now
            if (calls.size <= 2) Result.failure(RoutingException(RoutingError.SinConexion)) else Result.success(listOf(route.copy(id = "nueva")))
        }
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        engine.start(route)
        for (t in 0..4) {
            now = t * 1_000L
            engine.onFix(simulator.fixAt(20.0 + speedCocheMps * t, speedCocheMps, now))
        }

        // Desvío claro desde t = 5 s: 1.er intento con la 2.ª muestra (t = 6 s).
        for (t in 5..16) {
            now = t * 1_000L
            engine.onFix(simulator.fixAt(20.0 + speedCocheMps * 5, speedCocheMps, now, lateralOffsetM = 120.0))
            // Mientras reintenta, la tarjeta sigue en «recalculando».
            if (t >= 6 && calls.size < 3) assertTrue(engine.state.value.recalculating, "t=$t")
        }
        assertEquals(listOf(6_000L, 8_000L, 12_000L), calls.take(3), "1.er fallo: +2 s; 2.º fallo: +4 s")
        assertEquals(2, events.count { it is NavigationEvent.RerouteFailed })
        assertEquals(1, events.count { it is NavigationEvent.Rerouted })
        assertEquals("nueva", engine.state.value.route?.id)
        assertEquals(RoutingError.SinConexion, events.filterIsInstance<NavigationEvent.RerouteFailed>().first().error)
        assertEquals(0, repo.lastRequest?.alternates, "el recálculo no pide alternativas")
        assertEquals(TravelMode.COCHE, repo.lastRequest?.mode)
    }

    @Test
    fun tras_un_recalculo_con_exito_el_cooldown_de_5s_frena_el_siguiente() {
        val route = loadValhallaFixtureRoute("olmar_urbano_auto.json", TravelMode.COCHE)
        val calls = mutableListOf<Long>()
        var now = 0L
        val (engine, _, _) = harness { _ ->
            calls += now
            Result.success(listOf(route.copy(id = "r${calls.size}")))
        }
        val simulator = TraceSimulator(RouteGeometry(route.geometry))
        engine.start(route)
        // La ruta «nueva» es la misma: el coche sigue 120 m a un lado y vuelve a salirse al instante.
        for (t in 0..14) {
            now = t * 1_000L
            engine.onFix(simulator.fixAt(20.0 + speedCocheMps * 2, speedCocheMps, now, lateralOffsetM = 120.0))
        }
        assertEquals(listOf(1_000L, 6_000L, 11_000L), calls, "mínimo 5 s entre recálculos")
    }

    private fun syntheticRoute(id: String, points: List<LatLng>, lengthM: Double) = Route(
        id = id,
        mode = TravelMode.PIE,
        origin = Waypoint(points.first(), "Inicio"),
        destination = Waypoint(points.last(), "Fin"),
        geometry = points,
        lengthM = lengthM,
        durationS = lengthM / speedPieMps,
        legs = listOf(Leg(lengthM, lengthM / speedPieMps, 0..0)),
        maneuvers = listOf(arrivalManeuver(points.last(), lengthM)),
    )

    // ---- utilidades de geometria sintetica ----

    private fun fixAt(geometry: RouteGeometry, alongM: Double, timeMs: Long) = com.nothingmaps.core.model.LocationFix(
        position = geometry.pointAt(alongM),
        accuracyM = 5f,
        bearingDeg = geometry.bearingAt(alongM),
        speedMps = speedPieMps.toFloat(),
        timeMs = timeMs,
    )

    private fun arrivalManeuver(point: LatLng, offsetM: Double) = Maneuver(
        kind = ManeuverKind.LLEGADA,
        instruction = "Has llegado",
        streetName = null,
        distanceM = 0.0,
        durationS = 0.0,
        point = point,
        offsetM = offsetM,
        shapeIndex = 0,
        bearingBefore = null,
        bearingAfter = null,
    )

    private fun metersNorth(base: LatLng, m: Double): LatLng = LatLng(base.lat + m / 111_320.0, base.lon)

    private fun metersEast(base: LatLng, m: Double): LatLng {
        val lonPerMeter = 1.0 / (111_320.0 * cos(Math.toRadians(base.lat)))
        return LatLng(base.lat, base.lon + m * lonPerMeter)
    }
}
