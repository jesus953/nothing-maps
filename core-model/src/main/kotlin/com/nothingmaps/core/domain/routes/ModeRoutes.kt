package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RoutingError
import com.nothingmaps.core.model.TravelMode

/** Estado de calculo de un modo en el planificador (brief SS9.4): "— min" mientras `Calculando`. */
data class ModeRoutes(val mode: TravelMode, val status: ModeStatus, val routes: List<Route>)

sealed interface ModeStatus {
    data object Calculando : ModeStatus
    data object Lista : ModeStatus
    data class Error(val error: RoutingError) : ModeStatus
}
