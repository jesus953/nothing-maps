package com.nothingmaps.core.model

sealed interface NavigationEvent {
    data class Started(val route: Route) : NavigationEvent
    data class Announce(val mode: TravelMode, val maneuverIndex: Int, val maneuver: Maneuver,
                        val stage: AnnounceStage, val distanceM: Double) : NavigationEvent   // una vez por umbral
    data object OffRoute : NavigationEvent
    data class Rerouted(val route: Route) : NavigationEvent
    data class RerouteFailed(val error: RoutingError) : NavigationEvent
    data object Arrived : NavigationEvent
    data object Stopped : NavigationEvent
}
