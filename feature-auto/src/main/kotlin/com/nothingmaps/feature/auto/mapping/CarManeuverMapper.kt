package com.nothingmaps.feature.auto.mapping

import androidx.car.app.model.CarIcon
import androidx.car.app.navigation.model.Maneuver as CarManeuver
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind

/**
 * [ManeuverKind] → `Maneuver` de la Car App Library (docs/plan-auto.md §2.6, D-35), para el clúster/HUD y la
 * accesibilidad; el icono lo pone quien llama (matriz de puntos, `DotMatrixBitmaps`).
 *
 * - Los 8 tipos: `RECTO→STRAIGHT`, `DERECHA/IZQUIERDA→TURN_NORMAL_*`, `LEVE_*→TURN_SLIGHT_*`,
 *   `CAMBIO_SENTIDO→U_TURN_LEFT` (se circula por la derecha), `LLEGADA→DESTINATION`.
 * - `ROTONDA`: antihoraria (España) o horaria si `roundaboutClockwise`. Con número de salida (≥ 1) →
 *   `ROUNDABOUT_ENTER_AND_EXIT_CCW/CW` + `setRoundaboutExitNumber`; sin él → `ROUNDABOUT_ENTER_CCW/CW`, porque
 *   `Maneuver.Builder.build()` lanza si un tipo `ENTER_AND_EXIT` no lleva número de salida.
 * - La primera maniobra de la ruta → `DEPART` (salvo que sea ya la llegada).
 */
object CarManeuverMapper {

    /** Tipo `Maneuver.TYPE_*` para una maniobra del motor. [isFirst] = índice 0 de la ruta. */
    fun type(
        kind: ManeuverKind,
        exitNumber: Int? = null,
        clockwise: Boolean = false,
        isFirst: Boolean = false,
    ): Int {
        if (isFirst && kind != ManeuverKind.LLEGADA) return CarManeuver.TYPE_DEPART
        return when (kind) {
            ManeuverKind.RECTO -> CarManeuver.TYPE_STRAIGHT
            ManeuverKind.DERECHA -> CarManeuver.TYPE_TURN_NORMAL_RIGHT
            ManeuverKind.IZQUIERDA -> CarManeuver.TYPE_TURN_NORMAL_LEFT
            ManeuverKind.LEVE_DERECHA -> CarManeuver.TYPE_TURN_SLIGHT_RIGHT
            ManeuverKind.LEVE_IZQUIERDA -> CarManeuver.TYPE_TURN_SLIGHT_LEFT
            ManeuverKind.CAMBIO_SENTIDO -> CarManeuver.TYPE_U_TURN_LEFT
            ManeuverKind.ROTONDA -> when {
                validExit(exitNumber) == null && clockwise -> CarManeuver.TYPE_ROUNDABOUT_ENTER_CW
                validExit(exitNumber) == null -> CarManeuver.TYPE_ROUNDABOUT_ENTER_CCW
                clockwise -> CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW
                else -> CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW
            }
            ManeuverKind.LLEGADA -> CarManeuver.TYPE_DESTINATION
        }
    }

    /** `Maneuver` de car-app listo para un `Step`. */
    fun map(
        kind: ManeuverKind,
        exitNumber: Int? = null,
        clockwise: Boolean = false,
        isFirst: Boolean = false,
        icon: CarIcon? = null,
    ): CarManeuver {
        val type = type(kind, exitNumber, clockwise, isFirst)
        val builder = CarManeuver.Builder(type)
        if (type == CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW || type == CarManeuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW) {
            builder.setRoundaboutExitNumber(validExit(exitNumber)!!)
        }
        if (icon != null) builder.setIcon(icon)
        return builder.build()
    }

    /** Atajo desde la maniobra del modelo; [index] es su posición en `Route.maneuvers`. */
    fun map(maneuver: Maneuver, index: Int, icon: CarIcon? = null): CarManeuver =
        map(maneuver.kind, maneuver.exitNumber, maneuver.roundaboutClockwise, isFirst = index == 0, icon = icon)

    private fun validExit(exitNumber: Int?): Int? = exitNumber?.takeIf { it >= 1 }
}
