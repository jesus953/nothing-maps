package com.nothingmaps.feature.auto.navigation

import androidx.car.app.navigation.NavigationManager
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.navigation.TestNavigationManager
import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `CarNavigationCoordinator` con el `TestNavigationManager` de car-app-testing (plan-auto.md §5.2): start/end siguen a
 * la navegación del motor, `Trip` a ≤ 1 Hz, parada desde el coche, AUTO_DRIVE y la alimentación sin servicio (D-37).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarNavigationCoordinatorTest {

    private val carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
    private val navManager = carContext.getCarService(NavigationManager::class.java) as TestNavigationManager
    private val engine = FakeEngine()
    private val session = FakeSession(engine)
    private val simulation = FakeSimulation()
    private val fix = LocationFix(LatLng(37.15, -1.89), 5f, 30f, 22f, 1_000L)
    private val location = FakeLocation(listOf(fix, fix.copy(timeMs = 2_000L)))

    private fun TestScope.coordinator(debug: Boolean = true): CarNavigationCoordinator =
        CarNavigationCoordinator(
            navigationManager = navManager,
            engine = engine,
            session = session,
            simulation = simulation,
            location = location,
            debug = debug,
            callbackExecutor = { it.run() },
            tripMapper = CarTripMapper(icon = { _, _ -> null }, zone = ZoneId.of("Europe/Madrid")),
            clock = { testScheduler.currentTime },
        ).also {
            it.start(backgroundScope)
            runCurrent()
        }

    @Test
    fun `el callback se pone antes de empezar y sin navegar no hay nada`() = runTest {
        coordinator()
        assertNotNull(navManager.navigationManagerCallback)
        assertEquals(0, navManager.navigationStartedCount)
        assertTrue(navManager.tripsSent.isEmpty())
    }

    @Test
    fun `start y end siguen al motor y se mandan Trip mientras se navega`() = runTest {
        val c = coordinator()
        session.start(CarNavFixtures.route())
        runCurrent()
        assertEquals(1, navManager.navigationStartedCount)
        assertTrue(c.navigating)
        assertEquals(1, navManager.tripsSent.size)
        assertTrue(navManager.tripsSent.last().isLoading, "preparando: aún sin primer fix")

        engine.mutableState.value = CarNavFixtures.navigating(150.0)
        advanceTimeBy(1_001)
        assertEquals(2, navManager.tripsSent.size)
        assertEquals("A-334", navManager.tripsSent.last().steps.first().cue?.toCharSequence().toString())

        session.stop()
        runCurrent()
        assertEquals(1, navManager.navigationEndedCount)
        assertFalse(c.navigating)
        val sent = navManager.tripsSent.size
        advanceTimeBy(5_000)
        assertEquals(sent, navManager.tripsSent.size, "sin navegación no se manda nada")
    }

    @Test
    fun `como mucho un Trip por segundo y siempre con el ultimo estado`() = runTest {
        coordinator()
        engine.mutableState.value = CarNavFixtures.navigating(100.0)
        runCurrent()
        assertEquals(1, navManager.tripsSent.size)
        for (m in 110..190 step 10) {
            engine.mutableState.value = CarNavFixtures.navigating(m.toDouble())
            advanceTimeBy(100)
        }
        assertEquals(1, navManager.tripsSent.size, "en menos de 1 s no sale otro")
        advanceTimeBy(200)
        assertEquals(2, navManager.tripsSent.size)
        // El último estado (190 m): 410 m hasta el giro.
        assertEquals(410.0, navManager.tripsSent.last().stepTravelEstimates.first().remainingDistance!!.displayDistance)
    }

    @Test
    fun `desvio y recalculo - Trip cargando y luego la ruta nueva`() = runTest {
        coordinator()
        engine.mutableState.value = CarNavFixtures.navigating(300.0)
        runCurrent()
        engine.mutableState.value = CarNavFixtures.navigating(320.0, recalculating = true)
        advanceTimeBy(1_001)
        assertTrue(navManager.tripsSent.last().isLoading)
        engine.mutableState.value = CarNavFixtures.navigating(0.0, route = CarNavFixtures.route("r2")).copy(
            currentManeuverIndex = 1, currentManeuver = CarNavFixtures.maneuvers[1], nextManeuver = CarNavFixtures.maneuvers[2],
            distanceToManeuverM = 600.0,
        )
        advanceTimeBy(1_001)
        assertFalse(navManager.tripsSent.last().isLoading)
        assertEquals(1, navManager.navigationStartedCount, "el recálculo no reinicia la navegación")
    }

    @Test
    fun `llegada - el finalizador para el motor y el coche da la navegacion por terminada`() = runTest {
        coordinator()
        engine.mutableState.value = CarNavFixtures.navigating(1_850.0)
        runCurrent()
        engine.mutableState.value = CarNavFixtures.arrived()
        runCurrent()
        engine.stop()
        runCurrent()
        assertEquals(1, navManager.navigationEndedCount)
    }

    @Test
    fun `parada desde el coche para la sesion`() = runTest {
        coordinator()
        session.start(CarNavFixtures.route())
        runCurrent()
        navManager.navigationManagerCallback!!.onStopNavigation()
        runCurrent()
        assertEquals(1, session.stops)
        assertTrue(engine.state.value.route == null, "motor parado")
    }

    @Test
    fun `AUTO_DRIVE activa la simulacion tambien en la version normal`() = runTest {
        coordinator(debug = false)
        navManager.navigationManagerCallback!!.onAutoDriveEnabled()
        assertEquals(1, simulation.enables)
    }

    @Test
    fun `AUTO_DRIVE en depuracion`() = runTest {
        coordinator(debug = true)
        navManager.navigationManagerCallback!!.onAutoDriveEnabled()
        assertEquals(1, simulation.enables)
    }

    @Test
    fun `D-37 - sin servicio el coche alimenta el motor tras la espera`() = runTest {
        coordinator()
        engine.mutableState.value = CarNavFixtures.navigating(100.0) // navegando, pero session.isActive = false
        runCurrent()
        assertTrue(engine.fixes.isEmpty(), "primero se da tiempo al servicio")
        advanceTimeBy(3_001)
        assertEquals(2, engine.fixes.size)
    }

    @Test
    fun `D-37 - con el servicio en marcha no se pisa`() = runTest {
        coordinator()
        session.start(CarNavFixtures.route())
        advanceTimeBy(10_000)
        assertTrue(engine.fixes.isEmpty())
        assertEquals(0, location.requests)
    }

    @Test
    fun `al cerrar la sesion del coche - navigationEnded y fuera el callback`() = runTest {
        val c = coordinator()
        session.start(CarNavFixtures.route())
        runCurrent()
        c.stop()
        assertEquals(1, navManager.navigationEndedCount)
        assertNull(navManager.navigationManagerCallback)
        assertTrue(session.isActive.value, "desconectar el coche no para la navegación del móvil")
    }
}
