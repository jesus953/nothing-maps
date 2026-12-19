package com.nothingmaps.feature.navigation.trip

import android.util.Log
import com.nothingmaps.core.domain.navigation.SpeedSmoother
import com.nothingmaps.core.domain.navigation.TripRecorder
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.model.LocationFix
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [TripRecorder] de la sesión de navegación en curso, compartido entre el servicio (que le pasa cada fix REAL, a la vez
 * que al motor) y la pantalla (que pide el resumen al llegar o al cerrar). Se vacía al empezar cada sesión
 * ([AndroidNavigationSessionController.start]) y NO al pararla, para que el resumen siga disponible después.
 *
 * Con los mismos fixes calcula [speedKmh], la velocidad suavizada del mini velocímetro (bici y a pie, [SpeedSmoother]).
 */
@Singleton
class TripTracker(private val clock: () -> Long) : com.nothingmaps.core.domain.navigation.TripSummarySource {
    @Inject constructor() : this(System::currentTimeMillis)

    private val recorder = TripRecorder()
    private val smoother = SpeedSmoother()
    private var added = 0
    private val _speedKmh = MutableStateFlow<Int?>(null)
    val speedKmh: StateFlow<Int?> = _speedKmh.asStateFlow()

    fun reset() = synchronized(recorder) {
        // Diagnóstico (7-oct: un viaje se guardó con un solo punto, tomado al llegar): quién reinicia y cuántos fixes llegan.
        Log.i(TAG, "reset (fixes desde el anterior: $added)", Throwable("pila"))
        added = 0
        recorder.reset()
        smoother.reset()
        _speedKmh.value = null
    }

    fun add(fix: LocationFix) = synchronized(recorder) {
        recorder.add(fix)
        added++
        if (added % 30 == 1) Log.i(TAG, "fix $added: precisión ${fix.accuracyM} m, t=${fix.timeMs}, distancia=${recorder.summary().distanceM.toInt()} m")
        _speedKmh.value = smoother.add(fix, clock())
    }

    /** Velocidad a enseñar ahora: null si el último fix tiene más de 3 s (se pregunta cada segundo). */
    fun speedAt(nowMs: Long = clock()): Int? = synchronized(recorder) { smoother.valueAt(nowMs) }

    override fun summary(): TripSummary = synchronized(recorder) { recorder.summary() }
    private companion object {
        const val TAG = "TripTracker"
    }
}
