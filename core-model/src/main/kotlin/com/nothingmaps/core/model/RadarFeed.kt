package com.nothingmaps.core.model

import kotlinx.coroutines.flow.StateFlow

/**
 * Radares de la navegación en curso, de alcance de aplicación (A1, plan-radares-voz.md §4): lo calcula una sola vez
 * el `RadarController` de `:feature-navigation` siguiendo a `NavigationEngine.state`, y lo leen a la vez la pantalla
 * del móvil y el coche (que no depende de `:feature-*`, D-19). Así el aviso existe aunque la pantalla del móvil no
 * esté abierta y la voz de Hera no se dice dos veces.
 */
interface RadarFeed {
    /** Aviso vigente (solo en coche y navegando); null si no hay radar dentro de la distancia de aviso. */
    val alert: StateFlow<RadarAlert?>

    /** Radares de la ruta activa para pintarlos en el mapa (la misma lista mientras no cambie la ruta). */
    val cameras: StateFlow<List<LatLng>>
}
