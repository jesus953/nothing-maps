package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.navigation.ui.session.LiveSession
import com.nothingmaps.feature.navigation.ui.session.liveSessionFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred

/**
 * Fin de la navegación sin pantalla (revisión, punto 2): al llegar se para y se guarda aunque no exista
 * `NavigationViewModel`; «Salir» guarda si hay resumen; nunca se guarda dos veces la misma sesión.
 */
class NavigationTripFinisherTest {

    private val track = List(100) { i -> LatLng(37.15 + i * 1e-4, -1.89) }
    private var summary = TripSummary(1_100.0, 300.0, 320.0, 13.2, 25.0, track)
    private val archived = mutableListOf<Pair<SavedTrip, Boolean>>()
    private var stops = 0
    private val finisher = NavigationTripFinisher(
        summary = { summary },
        archive = { trip, _, withElevation ->
            archived += trip to withElevation
            CompletableDeferred<ElevationProfile?>(null)
        },
        stopSession = { stops++ },
        clock = { 5_000_000L },
        newId = { "viaje-${archived.size + 1}" },
    )

    private val navigating = NavigationState(phase = NavPhase.NAVEGANDO, mode = TravelMode.BICI)

    @Test
    fun al_llegar_para_y_guarda_una_sola_vez_aunque_no_haya_pantalla() {
        finisher.onStart()
        finisher.onEngineState(navigating)
        finisher.onEngineState(navigating.copy(phase = NavPhase.LLEGADA, arrived = true))

        assertEquals(1, stops)
        val (trip, withElevation) = archived.single()
        assertTrue(trip.arrived)
        assertEquals(TravelMode.BICI, trip.mode)
        assertEquals(5_000_000L, trip.endedAtMs)
        assertTrue(withElevation)
        val result = finisher.finished.value!!
        assertTrue(result.arrived && result.showSummary)

        // La pantalla (si existe) pide lo mismo al ver el motor parado: el mismo resultado, sin guardar otra vez.
        finisher.onEngineState(NavigationState())
        assertSame(result, finisher.finish(arrived = false))
        assertEquals(1, archived.size)
    }

    @Test
    fun salir_con_200_m_o_mas_guarda_sin_llegar_y_con_menos_no() {
        finisher.onStart()
        finisher.onEngineState(navigating)
        val out = finisher.finish(arrived = false)!!
        assertFalse(out.arrived)
        assertFalse(archived.single().first.arrived)

        summary = summary.copy(distanceM = 150.0)
        finisher.onStart()
        finisher.onEngineState(navigating.copy(mode = TravelMode.COCHE))
        val short = finisher.finish(arrived = false)!!
        assertFalse(short.showSummary)
        assertNull(short.trip)
        assertEquals(1, archived.size)
        assertEquals(2, stops)
    }

    @Test
    fun sin_sesion_o_sin_haber_navegado_no_hay_nada_que_terminar() {
        assertNull(finisher.finish(arrived = true))
        finisher.onEngineState(navigating.copy(arrived = true))   // sin onStart: se ignora
        assertNull(finisher.finished.value)
        finisher.onStart()
        assertNull(finisher.finish(arrived = false))              // arrancada pero sin estado activo del motor
        assertTrue(archived.isEmpty())
    }

    @Test
    fun al_volver_a_la_app_se_va_a_la_sesion_viva() {
        assertEquals(LiveSession.NAVEGACION, liveSessionFor(true, NavPhase.INACTIVA, false, false, false))
        assertEquals(LiveSession.NAVEGACION, liveSessionFor(false, NavPhase.RECALCULANDO, false, true, false))
        assertEquals(LiveSession.GRABACION, liveSessionFor(false, NavPhase.INACTIVA, true, false, false))
        assertEquals(LiveSession.RECUPERAR, liveSessionFor(false, NavPhase.INACTIVA, false, true, false))
        assertNull(liveSessionFor(false, NavPhase.INACTIVA, false, true, true))   // ya ofrecida en este proceso
        assertNull(liveSessionFor(false, NavPhase.INACTIVA, false, false, false))
    }
}
