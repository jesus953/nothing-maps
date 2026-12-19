package com.nothingmaps.feature.navigation.ui.session

import androidx.lifecycle.ViewModel
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.feature.navigation.record.RecordingSession
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Sesión viva a la que hay que llevar al usuario al volver a la app (revisión, punto 3). */
enum class LiveSession {
    NAVEGACION,  // → NavigationDest
    GRABACION,   // → RecordingDest
    RECUPERAR,   // → RecordDest: grabación interrumpida por la muerte del proceso (se ofrece una vez)
}

/**
 * A qué pantalla volver: navegación en curso antes que grabación (no pueden coincidir: una sesión a la vez); la
 * grabación interrumpida solo si no hay nada vivo y aún no se ha ofrecido en este proceso.
 */
fun liveSessionFor(
    navigationActive: Boolean,
    enginePhase: NavPhase,
    recordingActive: Boolean,
    hasRecoverable: Boolean,
    recoveryOffered: Boolean,
): LiveSession? = when {
    navigationActive || enginePhase != NavPhase.INACTIVA -> LiveSession.NAVEGACION
    recordingActive -> LiveSession.GRABACION
    hasRecoverable && !recoveryOffered -> LiveSession.RECUPERAR
    else -> null
}

/**
 * Para `NothingNavHost` (en `:app`): cada vez que la app vuelve a primer plano (arranque, toque en la notificación de
 * navegación o de grabación, vuelta desde recientes) pregunta [consume] y, si hay una sesión viva, va a su pantalla.
 * Con alcance de la actividad.
 */
@HiltViewModel
class ActiveSessionViewModel @Inject constructor(
    private val engine: NavigationEngine,
    private val navigation: NavigationSessionController,
    private val recording: RecordingSession,
) : ViewModel() {

    private var recoveryOffered = false

    /** La sesión viva ahora (y marca la recuperación como ofrecida si es lo que toca). */
    fun consume(): LiveSession? {
        val live = liveSessionFor(
            navigationActive = navigation.isActive.value,
            enginePhase = engine.state.value.phase,
            recordingActive = recording.state.value.active,
            hasRecoverable = recording.recoverable.value != null,
            recoveryOffered = recoveryOffered,
        )
        if (live == LiveSession.RECUPERAR) recoveryOffered = true
        return live
    }
}
