package com.nothingmaps.core.domain

import com.nothingmaps.core.model.EdgeUse
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteSegmentInfo
import com.nothingmaps.core.model.RouteTag
import com.nothingmaps.core.model.RouteTagKind

/**
 * Deriva los tags informativos de la hoja del planificador a pie/bici (brief SS9.4: "SENDERO 490 M", "ESCALERAS",
 * "SOMBRA PARCIAL"...) a partir de `RouteAttributes` (Valhalla /trace_attributes). Sin atributos, lista vacia.
 */
class RouteTagsUseCase {
    operator fun invoke(route: Route): List<RouteTag> {
        val segments = route.attributes?.segments ?: return emptyList()
        val tags = mutableListOf<RouteTag>()

        val senderoM = lengthOf(segments) { it.use == EdgeUse.SENDERO || it.use == EdgeUse.PISTA }
        if (senderoM > 0) tags += RouteTag(RouteTagKind.SENDERO, senderoM)

        if (segments.any { it.use == EdgeUse.ESCALERAS }) tags += RouteTag(RouteTagKind.ESCALERAS, null)

        val empedradoM = lengthOf(segments) { it.cobblestone }
        if (empedradoM > 0) tags += RouteTag(RouteTagKind.EMPEDRADO, empedradoM)

        val carrilBiciM = lengthOf(segments) { it.use == EdgeUse.CARRIL_BICI }
        if (carrilBiciM > 0) tags += RouteTag(RouteTagKind.CARRIL_BICI, carrilBiciM)

        val sinAsfaltarM = lengthOf(segments) { it.paved == false }
        if (sinAsfaltarM > 0) tags += RouteTag(RouteTagKind.SIN_ASFALTAR, sinAsfaltarM)

        return tags
    }

    private fun lengthOf(segments: List<RouteSegmentInfo>, predicate: (RouteSegmentInfo) -> Boolean): Double =
        segments.filter(predicate).sumOf { it.endM - it.startM }
}
