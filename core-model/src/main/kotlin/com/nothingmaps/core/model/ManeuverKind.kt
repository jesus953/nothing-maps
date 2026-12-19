package com.nothingmaps.core.model

/**
 * Los 8 tipos de maniobra de la app (brief §7.6): mismos nombres que `iconos/dot/ *.txt` e `iconos/ui/ *.svg`.
 * Las maniobras de Valhalla (type 1–39) se mapean a estos ocho en :feature-routes.
 */
enum class ManeuverKind {
    RECTO,
    DERECHA,
    IZQUIERDA,
    LEVE_DERECHA,
    LEVE_IZQUIERDA,
    CAMBIO_SENTIDO,
    ROTONDA,
    LLEGADA,
}
