package com.nothingmaps.feature.navigation.ui.navigation

import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.feature.navigation.trip.TripEndUi

/**
 * Estado de la pantalla de navegación (T6.3, plan §2.7 `NavigationUiState`, brief §9.5/§9.6). Los
 * componentes de `:core-ui` (`ManeuverCard`, `NavStatusSheet`, `Speedometer`, `ContextPill`, T1.4c)
 * reciben parámetros sueltos en vez de los tipos `…Ui` dedicados que marca el plan (`ManeuverCardUi`,
 * `SpeedUi`, `ToggleButtonUi`): esos tipos viven en `:core-ui` y esta tarea solo toca
 * `feature-navigation/`, así que se simplifican aquí sin cambiar lo que ya se pintó en T1.4c.
 */
data class NavigationUiState(
    val mode: TravelMode = TravelMode.COCHE,
    val phase: NavPhase = NavPhase.INACTIVA,
    // Tarjeta de maniobra
    val maneuverKind: ManeuverKind? = null,
    val distanceText: String = "",
    val streetName: String? = null,
    val nextManeuverKind: ManeuverKind? = null,
    val nextStreetName: String? = null,
    val recalculating: Boolean = false,
    // Aviso e indicaciones contextuales
    val warning: String? = null,
    val contextPillText: String? = null,
    // Radares (F10, solo coche): píldora en el sitio del aviso, señal de límite junto al velocímetro y los del entorno
    val radarText: String? = null,
    val radarOverLimit: Boolean = false,
    val radarLimitKmh: Int? = null,
    val radarCameras: List<LatLng> = emptyList(),
    // Botón `altavoz`: silencia la voz de Hera en este viaje (NavVoice)
    val voiceMuted: Boolean = false,
    // Velocímetro (coche: el grande de §9.5)
    val speedKmh: Int? = null,
    // Mini velocímetro (bici y a pie): velocidad de los fixes reales suavizada (TripTracker/SpeedSmoother)
    val miniSpeedKmh: Int? = null,
    val speedLimitKmh: Int? = null,
    // Hoja de estado
    val arrivalTime: String = "",
    val summary: String = "",
    // DotBar compacto de bici (§9.6): alturas del perfil + columna recorrida
    val elevationHeights: List<Float>? = null,
    val elevationProgressColumn: Int? = null,
    // Mapa
    val routesOnMap: List<RouteDisplay> = emptyList(),
    val puckPosition: LatLng? = null,
    val puckBearingDeg: Float? = null,
    val puckAccuracyM: Float = 8f,
    val cameraFollowing: Boolean = true,   // gesto del usuario -> false; `brujula` -> true
    val zoomOverrideDelta: Double = 0.0,   // FABs mas_zoom/menos_zoom, en pasos de zoom sobre NavCamera
    val arrived: Boolean = false,
    // Fin de ruta: si no es null, la hoja de estado se sustituye por el resumen (TripSummarySheet)
    val tripEnd: TripEndUi? = null,
    // Mandos de depuración (D-13): pulsación larga en la tarjeta = simulación; en la hora de llegada = desvío
    val debugControls: Boolean = false,
)

sealed interface NavUiEvent {
    data object VoiceToggled : NavUiEvent
    data object Close : NavUiEvent
    data object Recenter : NavUiEvent
    data object ZoomIn : NavUiEvent
    data object ZoomOut : NavUiEvent
    data object MapMovedByUser : NavUiEvent
    data object CardClicked : NavUiEvent
    data object Back : NavUiEvent
    data object SummaryClosed : NavUiEvent
    data object DebugToggleSimulation : NavUiEvent
    data object DebugInjectDetour : NavUiEvent
}

sealed interface NavUiEffect {
    data object OpenSteps : NavUiEffect
    data object Exit : NavUiEffect
    data class DebugMessage(val text: String) : NavUiEffect
}
