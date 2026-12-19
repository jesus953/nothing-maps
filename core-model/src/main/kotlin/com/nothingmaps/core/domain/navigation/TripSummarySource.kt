package com.nothingmaps.core.domain.navigation

/**
 * Resumen del viaje en curso (o del último, hasta que empiece otro). Lo implementa `TripTracker` de
 * `:feature-navigation`, que recibe los fixes reales desde el servicio; lo lee el coche para su pantalla de llegada
 * (el coche no depende de `:feature-*`, D-19).
 */
interface TripSummarySource {
    fun summary(): TripSummary
}
