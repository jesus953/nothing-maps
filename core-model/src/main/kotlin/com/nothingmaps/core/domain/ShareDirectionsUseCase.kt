package com.nothingmaps.core.domain

import com.nothingmaps.core.model.Route

/** Texto plano de las indicaciones + enlace geo: del destino, para el boton compartir de Pasos (brief SS9.7). */
class ShareDirectionsUseCase(private val format: FormatUseCase) {
    operator fun invoke(route: Route, title: String): String {
        val sb = StringBuilder()
        sb.append(title).append('\n')
        sb.append(format.distance(route.lengthM)).append(" · ").append(format.duration(route.durationS))
        sb.append('\n').append('\n')
        route.maneuvers.forEachIndexed { index, maneuver ->
            sb.append(index + 1).append(". ").append(maneuver.instruction)
            if (maneuver.distanceM > 0) sb.append(" (").append(format.distance(maneuver.distanceM)).append(')')
            sb.append('\n')
        }
        sb.append('\n')
        val dest = route.destination.position
        sb.append("geo:").append(dest.lat).append(',').append(dest.lon)
        return sb.toString()
    }
}
