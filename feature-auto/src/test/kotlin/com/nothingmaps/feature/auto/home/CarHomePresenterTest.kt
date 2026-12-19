package com.nothingmaps.feature.auto.home

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import com.nothingmaps.core.model.LocationProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

private class FakeLocation(
    var granted: Boolean = true,
    val fixesFlow: MutableSharedFlow<LocationFix> = MutableSharedFlow(replay = 1),
) : LocationProvider {
    override fun fixes(intervalMs: Long): Flow<LocationFix> = fixesFlow
    override fun compassHeading(): Flow<Float> = emptyFlow()
    override suspend fun lastKnown(): LocationFix? = null
    override fun hasPermission(): Boolean = granted
}

private fun fix(lat: Double = 37.0, lon: Double = -1.8) = LocationFix(LatLng(lat, lon), 5f, 90f, 0f, 0L)

/**
 * plan-auto.md §2.5 «Inicio»: solo sigue la posición con permiso y mientras está STARTED. JVM puro.
 *
 * El `fixJob` de [CarHomePresenter.onStart] vive mientras dura la pantalla (no termina solo): se construye con un
 * [CoroutineScope] propio en [UnconfinedTestDispatcher] (como `SearchViewModelTest`), que reacciona a cada
 * `emit`/`.value=` en el momento, sin depender de `advanceUntilIdle`; `runTest` no exige que termine (no es su
 * propio `backgroundScope`, así que no hace falta cancelarlo al acabar cada test).
 */
class CarHomePresenterTest {

    private fun scope(testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler): CoroutineScope =
        CoroutineScope(UnconfinedTestDispatcher(testScheduler))

    @Test
    fun sin_permiso_no_hay_puck_y_no_sigue_la_posicion() = runTest {
        val location = FakeLocation(granted = false)
        val presenter = CarHomePresenter(location, scope(testScheduler))
        presenter.onStart()
        location.fixesFlow.emit(fix())
        assertNull(presenter.state.value.puck)
        assertEquals(false, presenter.state.value.hasPermission)
    }

    @Test
    fun con_permiso_sigue_los_fixes_mientras_esta_started() = runTest {
        val location = FakeLocation(granted = true)
        val presenter = CarHomePresenter(location, scope(testScheduler))
        presenter.onStart()
        location.fixesFlow.emit(fix(lat = 37.25, lon = -1.86))
        assertEquals(LatLng(37.25, -1.86), presenter.state.value.puck?.position)
    }

    @Test
    fun onStop_deja_de_seguir() = runTest {
        val location = FakeLocation(granted = true)
        val presenter = CarHomePresenter(location, scope(testScheduler))
        presenter.onStart()
        location.fixesFlow.emit(fix(lat = 1.0, lon = 1.0))
        presenter.onStop()
        location.fixesFlow.emit(fix(lat = 2.0, lon = 2.0))
        assertEquals(LatLng(1.0, 1.0), presenter.state.value.puck?.position)
    }

    @Test
    fun onStart_vuelve_a_comprobar_el_permiso_en_vivo() = runTest {
        val location = FakeLocation(granted = false)
        val presenter = CarHomePresenter(location, scope(testScheduler))
        presenter.onStart() // sin permiso: no sigue
        assertEquals(false, presenter.state.value.hasPermission)
        location.granted = true // concedido en el móvil mientras se veía CarPermissionScreen
        presenter.onStart() // la pantalla vuelve a STARTED (popToRoot) y re-evalúa sola
        assertTrue(presenter.state.value.hasPermission)
        location.fixesFlow.emit(fix(lat = 9.0, lon = 9.0))
        assertEquals(LatLng(9.0, 9.0), presenter.state.value.puck?.position)
    }

    @Test
    fun evento_OpenSearch_emite_el_efecto() = runTest {
        val presenter = CarHomePresenter(FakeLocation(), scope(testScheduler))
        presenter.onEvent(CarHomeEvent.OpenSearch)
        assertEquals(CarHomeEffect.NavigateToSearch, presenter.effects.first())
    }

    @Test
    fun evento_PermissionResult_concedido_reengancha_el_seguimiento() = runTest {
        val location = FakeLocation(granted = false)
        val presenter = CarHomePresenter(location, scope(testScheduler))
        location.granted = true // concedido de verdad: el evento solo llega como true cuando ya lo está
        presenter.onEvent(CarHomeEvent.PermissionResult(granted = true))
        assertTrue(presenter.state.value.hasPermission)
        location.fixesFlow.emit(fix(lat = 3.0, lon = 3.0))
        assertEquals(LatLng(3.0, 3.0), presenter.state.value.puck?.position)
    }
}
