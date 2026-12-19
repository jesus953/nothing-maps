package com.nothingmaps.core.model

enum class NavPhase { INACTIVA, PREPARANDO, NAVEGANDO, RECALCULANDO, LLEGADA, ERROR }
enum class ContextHint { ESCALERAS_PROXIMAS, SENDERO, EMPEDRADO }

data class NavigationState(
    val phase: NavPhase = NavPhase.INACTIVA,
    val mode: TravelMode = TravelMode.COCHE,
    val route: Route? = null,
    val currentManeuverIndex: Int = 0,
    val currentManeuver: Maneuver? = null,
    val nextManeuver: Maneuver? = null,
    val distanceToManeuverM: Double = 0.0,
    val traveledM: Double = 0.0,
    val remainingM: Double = 0.0,
    val remainingS: Double = 0.0,
    val etaEpochMs: Long? = null,
    val speedKmh: Int? = null,
    val speedLimitKmh: Int? = null,
    val position: LatLng? = null,           // proyectada sobre la ruta si no hay desvío
    val bearingDeg: Float? = null,
    val accuracyM: Float? = null,
    val offRoute: Boolean = false,
    val recalculating: Boolean = false,
    val arrived: Boolean = false,
    val traveledGeometry: List<LatLng> = emptyList(),
    val remainingGeometry: List<LatLng> = emptyList(),
    val progress: Float = 0f,               // 0..1
    val contextHint: ContextHint? = null,   // pie/bici
    val contextHintDistanceM: Double? = null,
    val error: RoutingError? = null,
)
// Plano a propósito: el mapeo a GlyphNavInput de glyph-code/README.md es directo (F8).
