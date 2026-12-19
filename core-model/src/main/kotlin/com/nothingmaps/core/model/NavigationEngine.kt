package com.nothingmaps.core.model

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface NavigationEngine {
    val state: StateFlow<NavigationState>        // UI, notificación y (F8) :glyph
    val events: SharedFlow<NavigationEvent>      // (F8) TTS y pitido; replay 0, buffer 16
    fun start(route: Route)
    fun onFix(fix: LocationFix)                  // lo alimenta la sesión del servicio a 1 Hz
    fun stop()
}

/** Arranque/parada de la sesión (engine + ubicación + servicio en primer plano). Impl. Android en :feature-navigation. */
interface NavigationSessionController {
    val isActive: StateFlow<Boolean>
    fun start(route: Route)
    fun stop()
}
