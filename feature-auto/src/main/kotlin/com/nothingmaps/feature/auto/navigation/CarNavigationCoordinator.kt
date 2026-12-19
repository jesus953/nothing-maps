package com.nothingmaps.feature.auto.navigation

import android.util.Log
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.LocationSimulation
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.NavigationState
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Puente entre la sesión de navegación del proceso (motor + servicio, D-31) y el `NavigationManager` del coche
 * (plan-auto.md §2.6/T9.6). Vive lo que la `Session` del coche: [start] en su creación y [stop] en su destrucción, en el
 * hilo principal (car-app lo exige).
 *
 * - El callback se registra **antes** de `navigationStarted` (car-app lanza si no) y desde el principio, para que el
 *   `AUTO_DRIVE` del DHU llegue aunque aún no se navegue.
 * - `navigationStarted`/`navigationEnded` siguen a la fase del motor (activa = cualquier fase salvo INACTIVA: así el
 *   coche se entera también si la navegación se empieza o se para en el móvil).
 * - `updateTrip` como mucho una vez por segundo y siempre con el último estado (clúster y HUD).
 * - `onStopNavigation` (el coche para la navegación, p. ej. otra app empieza a navegar) → `session.stop()`.
 * - `onAutoDriveEnabled` → `simulation.enable()`, solo en depuración ([debug]).
 * - D-37: si se navega pero el servicio en primer plano no está (Android 14+ no deja arrancarlo con el móvil bloqueado,
 *   o se murió), el coordinador alimenta él mismo al motor con [location] mientras viva la sesión del coche.
 */
class CarNavigationCoordinator(
    private val navigationManager: NavigationManager,
    private val engine: NavigationEngine,
    private val session: NavigationSessionController,
    private val simulation: LocationSimulation,
    private val location: LocationProvider,
    private val debug: Boolean,
    private val callbackExecutor: Executor,
    private val tripMapper: CarTripMapper = CarTripMapper(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val feedGraceMs: Long = FEED_GRACE_MS,
) {
    private var jobs: List<Job> = emptyList()
    private var callbackSet = false

    /** true entre `navigationStarted` y `navigationEnded`. */
    var navigating: Boolean = false
        private set

    private val callback = object : NavigationManagerCallback {
        override fun onStopNavigation() {
            Log.i(TAG, "el coche para la navegación")
            navigating = false // car-app ya da la navegación por terminada antes de llamarnos
            session.stop()
        }

        override fun onAutoDriveEnabled() {
            // También en la versión normal (cliente, 8-oct): solo el emulador del PC manda AUTO_DRIVE.
            Log.i(TAG, "AUTO_DRIVE (depuración: $debug)")
            simulation.enable()
        }
    }

    fun start(scope: CoroutineScope) {
        if (jobs.isNotEmpty()) return
        navigationManager.setNavigationManagerCallback(callbackExecutor, callback)
        callbackSet = true
        val trips = Channel<NavigationState>(Channel.CONFLATED)
        jobs = listOf(
            scope.launch {
                engine.state.collect { state ->
                    onPhase(state.phase != NavPhase.INACTIVA)
                    trips.trySend(state)
                }
            },
            scope.launch {
                for (state in trips) {
                    if (navigating && state.phase != NavPhase.INACTIVA) {
                        runCatching { navigationManager.updateTrip(tripMapper.trip(state, clock())) }
                            .onFailure { Log.w(TAG, "updateTrip", it) }
                        delay(TRIP_INTERVAL_MS) // ≤ 1 Hz: lo que llegue mientras tanto se queda en el último estado
                    }
                }
            },
            scope.launch { feedEngineWithoutService() },
        )
    }

    fun stop() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        onPhase(false)
        if (callbackSet) {
            runCatching { navigationManager.clearNavigationManagerCallback() }.onFailure { Log.w(TAG, "clear callback", it) }
            callbackSet = false
        }
    }

    private fun onPhase(active: Boolean) {
        if (active == navigating) return
        runCatching { if (active) navigationManager.navigationStarted() else navigationManager.navigationEnded() }
            .onSuccess { navigating = active }
            .onFailure { Log.w(TAG, if (active) "navigationStarted" else "navigationEnded", it) }
    }

    /** D-37: ubicación para el motor mientras se navega sin servicio (tras una espera, para no pisar su arranque). */
    private suspend fun feedEngineWithoutService() {
        combine(engine.state, session.isActive) { state, serviceUp -> state.phase != NavPhase.INACTIVA && !serviceUp }
            .distinctUntilChanged()
            .collectLatest { needed ->
                if (!needed) return@collectLatest
                delay(feedGraceMs)
                if (!location.hasPermission()) return@collectLatest
                Log.i(TAG, "sin servicio de navegación: el coche alimenta el motor (D-37)")
                runCatching { location.fixes(TRIP_INTERVAL_MS).collect(engine::onFix) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else Log.w(TAG, "ubicación", it) }
            }
    }

    private companion object {
        const val TAG = "NothingCar"
        const val TRIP_INTERVAL_MS = 1_000L
        const val FEED_GRACE_MS = 3_000L
    }
}
