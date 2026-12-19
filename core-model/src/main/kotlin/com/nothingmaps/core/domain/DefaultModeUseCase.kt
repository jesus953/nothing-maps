package com.nothingmaps.core.domain

import com.nothingmaps.core.model.TravelMode

/** Modo por defecto para un acceso rapido/lugar segun su distancia (brief SS9.1): a pie si < 2 km, si no coche. */
class DefaultModeUseCase {
    operator fun invoke(distanceM: Double): TravelMode =
        if (distanceM < 2_000.0) TravelMode.PIE else TravelMode.COCHE
}
