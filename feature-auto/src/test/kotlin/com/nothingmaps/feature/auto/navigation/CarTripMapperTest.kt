package com.nothingmaps.feature.auto.navigation

import androidx.car.app.model.CarText
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Maneuver
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationState
import java.time.ZoneId
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `CarTripMapper` (plan-auto.md §2.6): el `Trip` del clúster/HUD y las piezas de la plantilla. Robolectric (`sdk = 34`,
 * como el resto, D-14) por los modelos de car-app; el icono de matriz se sustituye por null (no se rasteriza).
 */
private fun CarText?.s(): String? = this?.toCharSequence()?.toString()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarTripMapperTest {

    private val mapper = CarTripMapper(icon = { _, _ -> null }, zone = ZoneId.of("Europe/Madrid"))
    private val now = 1_000L

    @Test
    fun `paso actual y siguiente con su maniobra, la via y el destino`() {
        val trip = mapper.trip(CarNavFixtures.navigating(150.0), now)
        assertFalse(trip.isLoading)
        assertEquals(2, trip.steps.size)
        val current = trip.steps[0]
        assertEquals("A-334", current.cue.s())
        assertEquals("A-334", current.road.s())
        assertEquals(Maneuver.TYPE_TURN_NORMAL_RIGHT, current.maneuver?.type)
        val next = trip.steps[1]
        assertEquals("Rotonda, 2.ª salida", next.cue.s())
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW, next.maneuver?.type)
        assertEquals(2, next.maneuver?.roundaboutExitNumber)
        assertEquals("Suimasa", trip.destinations.single().name.s())
        assertEquals("Calle Mayor", trip.currentRoad.s())
    }

    @Test
    fun `estimaciones - al paso en metros y al destino con la hora de llegada del motor`() {
        val trip = mapper.trip(CarNavFixtures.navigating(150.0), now)
        val step = trip.stepTravelEstimates[0]
        assertEquals(450.0, step.remainingDistance!!.displayDistance)
        assertEquals(Distance.UNIT_METERS, step.remainingDistance!!.displayUnit)
        assertEquals(45L, step.remainingTimeSeconds) // 450 de 1 750 m restantes en 175 s
        val dest = trip.destinationTravelEstimates.single()
        assertEquals(1.8, dest.remainingDistance!!.displayDistance)
        assertEquals(Distance.UNIT_KILOMETERS_P1, dest.remainingDistance!!.displayUnit)
        assertEquals(175L, dest.remainingTimeSeconds)
        assertEquals(1_000_000L, dest.arrivalTimeAtDestination!!.timeSinceEpochMillis)
        // El siguiente paso: lo que queda hasta la rotonda (450) + el tramo de la A-334 (900).
        assertEquals(1.4, trip.stepTravelEstimates[1].remainingDistance!!.displayDistance)
    }

    @Test
    fun `la primera maniobra es la salida`() {
        val start = CarNavFixtures.navigating(0.0).copy(
            currentManeuverIndex = 0,
            currentManeuver = CarNavFixtures.maneuvers[0],
            nextManeuver = CarNavFixtures.maneuvers[1],
            distanceToManeuverM = 0.0,
        )
        assertEquals(Maneuver.TYPE_DEPART, mapper.trip(start, now).steps[0].maneuver?.type)
    }

    @Test
    fun `vuelta en U por la izquierda y la llegada detras`() {
        val trip = mapper.trip(CarNavFixtures.navigating(1_600.0), now)
        assertEquals(Maneuver.TYPE_U_TURN_LEFT, trip.steps[0].maneuver?.type)
        assertEquals(Maneuver.TYPE_DESTINATION, trip.steps[1].maneuver?.type)
    }

    @Test
    fun `recalculando - Trip cargando sin pasos (car-app no los admite) pero con destino`() {
        val trip = mapper.trip(CarNavFixtures.navigating(300.0, recalculating = true), now)
        assertTrue(trip.isLoading)
        assertTrue(trip.steps.isEmpty())
        assertEquals(1, trip.destinations.size)
    }

    @Test
    fun `preparando - cargando y la llegada estimada con el reloj`() {
        val trip = mapper.trip(CarNavFixtures.preparing(), now)
        assertTrue(trip.isLoading)
        assertEquals(now + 190_000L, trip.destinationTravelEstimates.single().arrivalTimeAtDestination!!.timeSinceEpochMillis)
    }

    @Test
    fun `llegada - sin pasos y a cero`() {
        val trip = mapper.trip(CarNavFixtures.arrived(), now)
        assertFalse(trip.isLoading)
        assertTrue(trip.steps.isEmpty())
        assertEquals(0L, trip.destinationTravelEstimates.single().remainingTimeSeconds)
    }

    @Test
    fun `sin nombre de destino usa Destino y la linea extra del tramo va en el TravelEstimate`() {
        val s = CarNavFixtures.navigating(150.0)
        val noName = s.copy(route = s.route!!.copy(destination = s.route!!.destination.copy(name = "")))
        assertEquals("Destino", mapper.trip(noName, now).destinations.single().name.s())
        val ui = CarNavUiMapper.map(s, null, com.nothingmaps.core.domain.FormatUseCase(), now)
        assertEquals("Tramo · media 87 / 90", mapper.destinationEstimate(ui, now, "Tramo · media 87 / 90").tripText.s())
    }

    @Test
    fun `estado inactivo no rompe el mapeo`() {
        val trip = mapper.trip(NavigationState(phase = NavPhase.INACTIVA), now)
        assertTrue(trip.isLoading)
    }
}
