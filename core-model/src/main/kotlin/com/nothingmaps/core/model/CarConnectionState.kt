package com.nothingmaps.core.model

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ¿Hay una sesión de Android Auto abierta? La marca `NothingCarSession` de `:feature-auto` al crearse y al destruirse;
 * la lee `NavVoice` para aplicar «Voz en el coche» ([CarVoiceMode]) solo mientras se conduce con el coche conectado.
 */
@Singleton
class CarConnectionState @Inject constructor() {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    fun setConnected(connected: Boolean) {
        _connected.value = connected
    }
}

/**
 * Micro de la búsqueda por voz del coche. [COCHE]: el del coche (`CarAudioRecord`); Android Auto pone entonces su
 * indicador de micro (un pill con onda) y oscurece la pantalla, y no se puede quitar. [MOVIL]: el del teléfono, sin esa
 * capa (cliente, 8-oct), aunque oye peor si el móvil está lejos.
 */
enum class CarMicSource { COCHE, MOVIL }

/** Ajustes → Android Auto → «Voz en el coche»: qué dice Hera mientras el móvil está conectado al coche. */
enum class CarVoiceMode {
    /** Maniobras, radares y frases («Vamos para allá»). */
    TODO,
    /** Solo avisos de radar, semáforo y tramo. */
    SOLO_RADARES,
    /** Solo las indicaciones de maniobra (giros, rotondas, llegada, recálculo). */
    SOLO_MANIOBRAS,
    /** Un «tin» corto y suave en cada indicación de maniobra, en vez de la voz. Sin radares ni frases. */
    PITIDO,
    /** Nada. */
    NADA,
}
