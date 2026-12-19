package com.nothingmaps.feature.navigation.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.feature.navigation.record.RecordingSession
import com.nothingmaps.feature.navigation.service.di.ApplicationScope
import com.nothingmaps.feature.navigation.trip.FinishedNavigation
import com.nothingmaps.feature.navigation.trip.NavigationTripFinisher
import com.nothingmaps.feature.navigation.trip.TripArchiver
import com.nothingmaps.feature.navigation.trip.TripTracker
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Implementación Android de `NavigationSessionController` (contrato en `:core-model`, T6.2): arranca
 * el motor con la ruta elegida y, con él ya en marcha, sube [NavigationService] en primer plano para
 * que siga alimentándolo con ubicación aunque la app pase a segundo plano (brief §10.5).
 *
 * El servicio es de tipo `location`: en Android 14+ `startForeground` lanza `SecurityException` sin permiso de
 * ubicación, así que sin permiso no se arranca (el motor sí, para que la pantalla muestre la ruta). Si el servicio
 * muere por su cuenta, avisa con [onServiceDestroyed] y [isActive] vuelve a `false`.
 *
 * Una sola sesión de ubicación a la vez: si hay una grabación libre en curso ([RecordingSession]), empezar a navegar
 * la termina y la guarda en el historial (no se pierde nada). La pestaña «Rutas» no deja grabar mientras se navega.
 *
 * El fin de la sesión no depende de la pantalla ([NavigationTripFinisher]): el controlador sigue al motor desde el
 * alcance de la aplicación y, al llegar, para el servicio y guarda el viaje aunque la app no esté abierta. [stop]
 * («Cerrar», «Salir» de la notificación, el coche) también guarda el viaje si hay resumen (≥ 200 m).
 */
@Singleton
class AndroidNavigationSessionController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: NavigationEngine,
    private val tripTracker: TripTracker,
    private val recording: RecordingSession,
    archiver: TripArchiver,
    @ApplicationScope scope: CoroutineScope,
    /** Solo para crearlo con la sesión: escucha al motor por su cuenta (indicaciones y frases de Hera). */
    @Suppress("unused") private val navVoice: com.nothingmaps.feature.navigation.voice.NavVoice,
    /** Ídem: los radares siguen al motor desde el alcance de la aplicación (móvil y coche, A1). */
    @Suppress("unused") private val radar: com.nothingmaps.feature.navigation.radar.RadarController,
) : NavigationSessionController {

    private val _isActive = MutableStateFlow(false)
    override val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private val finisher = NavigationTripFinisher(
        summary = tripTracker::summary,
        archive = { trip, track, withElevation -> archiver.archive(trip, track, withElevation) },
        stopSession = ::stopEngineAndService,
    )

    /** Última sesión terminada (el resumen de la pantalla sale de aquí). */
    val finished: StateFlow<FinishedNavigation?> = finisher.finished

    init {
        scope.launch { engine.state.collect { finisher.onEngineState(it) } }
    }

    override fun start(route: Route) {
        if (recording.state.value.active) recording.finish()
        finisher.onStart()
        tripTracker.reset()
        engine.start(route)
        if (!hasLocationPermission()) {
            _isActive.value = false
            return
        }
        ContextCompat.startForegroundService(context, NavigationService.intent(context))
        _isActive.value = true
    }

    /** Para la sesión y, si había una en curso con resumen, guarda el viaje (sin llegar). */
    override fun stop() {
        finisher.finish(arrived = false)
        stopEngineAndService()
    }

    /** Termina la sesión: para y archiva (idempotente). La pantalla lo llama al llegar o al cerrar. */
    fun finish(arrived: Boolean): FinishedNavigation? = finisher.finish(arrived)

    private fun stopEngineAndService() {
        engine.stop()
        context.stopService(NavigationService.intent(context))
        _isActive.value = false
    }

    /** Lo llama [NavigationService.onDestroy]: el servicio ya no alimenta al motor. */
    internal fun onServiceDestroyed() {
        _isActive.value = false
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
