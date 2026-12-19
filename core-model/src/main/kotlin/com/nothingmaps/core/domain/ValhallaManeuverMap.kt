package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ManeuverKind

/**
 * Mapea el `type` numerico de maniobra de Valhalla (1-39) a los 8 [ManeuverKind] de la app (D-10, corrige la
 * tabla de brief SS7.6: 12/13 son en realidad cambios de sentido y 30/31 transporte publico, no leve_izquierda).
 */
object ValhallaManeuverMap {
    fun kind(type: Int): ManeuverKind = when (type) {
        9, 18, 20, 23 -> ManeuverKind.LEVE_DERECHA
        10, 11 -> ManeuverKind.DERECHA
        12, 13 -> ManeuverKind.CAMBIO_SENTIDO
        14, 15 -> ManeuverKind.IZQUIERDA
        16, 19, 21, 24 -> ManeuverKind.LEVE_IZQUIERDA
        26, 27 -> ManeuverKind.ROTONDA
        4, 5, 6 -> ManeuverKind.LLEGADA
        else -> ManeuverKind.RECTO
    }
}
