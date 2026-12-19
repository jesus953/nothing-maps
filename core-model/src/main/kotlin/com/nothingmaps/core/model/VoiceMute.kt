package com.nothingmaps.core.model

import kotlinx.coroutines.flow.StateFlow

/**
 * Silencio de la voz de Hera durante el viaje en curso (el `altavoz` de la navegación). Lo implementa `NavVoice` de
 * `:feature-navigation` y lo comparten el móvil y el coche (que no depende de `:feature-*`, D-19): silenciar en uno
 * silencia en los dos. Se reinicia al empezar otro viaje.
 */
interface VoiceMute {
    val muted: StateFlow<Boolean>
    fun toggleMute()
}
