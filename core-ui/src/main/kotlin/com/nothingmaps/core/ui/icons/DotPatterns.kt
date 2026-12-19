package com.nothingmaps.core.ui.icons

import com.nothingmaps.core.model.ManeuverKind

/**
 * Patrones de puntos 9x9 por maniobra (brief §7.6), generados desde `iconos/dot/maniobras.json`.
 * No editar a mano: regenerar con `tools/icons_to_vd.py` si cambia el JSON de origen.
 */
object DotPatterns {
    /** [fila][columna], true = punto encendido. */
    fun of(kind: ManeuverKind): Array<BooleanArray> = when (kind) {
        ManeuverKind.RECTO -> RECTO
        ManeuverKind.DERECHA -> DERECHA
        ManeuverKind.IZQUIERDA -> IZQUIERDA
        ManeuverKind.LEVE_DERECHA -> LEVE_DERECHA
        ManeuverKind.LEVE_IZQUIERDA -> LEVE_IZQUIERDA
        ManeuverKind.CAMBIO_SENTIDO -> CAMBIO_SENTIDO
        ManeuverKind.ROTONDA -> ROTONDA
        ManeuverKind.LLEGADA -> LLEGADA
    }

    val RECTO: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, true, true, true, false, false, false),
        booleanArrayOf(false, false, true, false, true, false, true, false, false),
        booleanArrayOf(false, true, false, false, true, false, false, true, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false)
    )

    val DERECHA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, false, false, false, false, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, false, true, false),
        booleanArrayOf(false, false, true, true, true, true, true, true, true),
        booleanArrayOf(false, false, true, false, false, false, false, true, false),
        booleanArrayOf(false, false, true, false, false, false, true, false, false),
        booleanArrayOf(false, false, true, false, false, false, false, false, false),
        booleanArrayOf(false, false, true, false, false, false, false, false, false),
        booleanArrayOf(false, false, true, false, false, false, false, false, false)
    )

    val IZQUIERDA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, false, false, false, false, false, false),
        booleanArrayOf(false, false, true, false, false, false, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(true, true, true, true, true, true, true, false, false),
        booleanArrayOf(false, true, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, true, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false)
    )

    val LEVE_DERECHA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, false, true, true, true, true, true),
        booleanArrayOf(false, false, false, false, false, false, false, true, true),
        booleanArrayOf(false, false, false, false, false, false, true, false, true),
        booleanArrayOf(false, false, false, false, false, true, false, false, true),
        booleanArrayOf(false, false, false, false, true, false, false, false, true),
        booleanArrayOf(false, false, false, true, false, false, false, false, false),
        booleanArrayOf(false, false, false, true, false, false, false, false, false),
        booleanArrayOf(false, false, false, true, false, false, false, false, false),
        booleanArrayOf(false, false, false, true, false, false, false, false, false)
    )

    val LEVE_IZQUIERDA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(true, true, true, true, true, false, false, false, false),
        booleanArrayOf(true, true, false, false, false, false, false, false, false),
        booleanArrayOf(true, false, true, false, false, false, false, false, false),
        booleanArrayOf(true, false, false, true, false, false, false, false, false),
        booleanArrayOf(true, false, false, false, true, false, false, false, false),
        booleanArrayOf(false, false, false, false, false, true, false, false, false),
        booleanArrayOf(false, false, false, false, false, true, false, false, false),
        booleanArrayOf(false, false, false, false, false, true, false, false, false),
        booleanArrayOf(false, false, false, false, false, true, false, false, false)
    )

    val CAMBIO_SENTIDO: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, true, true, false, false, false, false),
        booleanArrayOf(false, false, true, false, false, true, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, true, false, false),
        booleanArrayOf(false, true, false, false, false, false, true, false, false),
        booleanArrayOf(false, true, false, false, false, false, true, false, false),
        booleanArrayOf(true, true, true, false, false, false, true, false, false),
        booleanArrayOf(false, true, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, false, false, false, true, false, false)
    )

    val ROTONDA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, false, false, false, false, false, true, true, true),
        booleanArrayOf(false, false, false, true, true, true, false, true, true),
        booleanArrayOf(false, false, true, false, false, false, true, false, true),
        booleanArrayOf(false, true, false, false, false, false, false, true, false),
        booleanArrayOf(false, true, false, false, false, false, false, true, false),
        booleanArrayOf(false, true, false, false, false, false, false, true, false),
        booleanArrayOf(false, false, true, false, false, false, true, false, false),
        booleanArrayOf(false, false, false, true, true, true, false, false, false),
        booleanArrayOf(false, false, false, false, true, false, false, false, false)
    )

    val LLEGADA: Array<BooleanArray> = arrayOf(
        booleanArrayOf(false, true, true, true, true, true, false, false, false),
        booleanArrayOf(false, true, true, true, true, true, true, false, false),
        booleanArrayOf(false, true, true, true, true, true, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(false, true, false, false, false, false, false, false, false),
        booleanArrayOf(true, true, true, false, false, false, false, false, false)
    )
}
