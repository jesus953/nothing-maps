package com.nothingmaps.core.map

import com.nothingmaps.core.map.overlay.RouteFeatures
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import kotlin.math.roundToInt

/** Márgenes de cámara en píxeles físicos (izquierda, arriba, derecha, abajo), el orden de `CameraPosition.padding`. */
internal data class PaddingPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun toDoubleArray(): DoubleArray = doubleArrayOf(left.toDouble(), top.toDouble(), right.toDouble(), bottom.toDouble())

    companion object {
        val Zero = PaddingPx(0, 0, 0, 0)
    }
}

/**
 * Lo que una pantalla quiere ver sobre el mapa. [NothingMapState.render] la recibe en cada recomposición (o del
 * host del coche) y aplica al estilo solo lo que cambie respecto a lo último aplicado ([SceneChanges]).
 */
internal data class MapScene(
    val routes: List<RouteDisplay> = emptyList(),
    val markers: MapMarkers = MapMarkers(),
    val staticDestination: Boolean = false,
    val gesturesEnabled: Boolean = true,
    val showHouseNumbers: Boolean = true,
    val hidePoiAt: LatLng? = null,
    /** Ajuste «Mostrar negocios en el mapa» (ver [PoiVisibility]): `false` oculta solo los negocios. */
    val showBusinesses: Boolean = true,
    val contentPadding: PaddingPx = PaddingPx.Zero,
)

/**
 * Partes de la escena que hay que reaplicar al pasar de lo último aplicado a lo nuevo. `lead` (puck o flecha) no
 * se aplica aquí: lo mueve el animador de [NothingMapState] fotograma a fotograma.
 */
internal data class SceneChanges(
    val routes: Boolean = false,
    val bubbles: Boolean = false,
    val fixedMarkers: Boolean = false,
    val lead: Boolean = false,
    val results: Boolean = false,
    val hidePoi: Boolean = false,
    val houseNumbers: Boolean = false,
    val padding: Boolean = false,
    val gestures: Boolean = false,
    val userMarkers: Boolean = false,
    val saved: Boolean = false,
    val businesses: Boolean = false,
    val radars: Boolean = false,
) {
    companion object {
        val ALL = SceneChanges(true, true, true, true, true, true, true, true, true, true, true, true, true)
        val NONE = SceneChanges()

        /** [old] = lo último aplicado (null = nada todavía, p. ej. estilo recién cargado). */
        fun between(old: MapScene?, new: MapScene): SceneChanges {
            if (old == null) return ALL
            if (old === new) return NONE
            val routesChanged = old.routes !== new.routes && old.routes != new.routes
            val om = old.markers
            val nm = new.markers
            return SceneChanges(
                routes = routesChanged,
                bubbles = routesChanged && bubbleKeys(old.routes) != bubbleKeys(new.routes),
                fixedMarkers = om.destination != nm.destination || om.marked != nm.marked || om.origin != nm.origin ||
                    old.staticDestination != new.staticDestination,
                lead = om.puck != nm.puck || om.navArrow != nm.navArrow,
                results = om.resultPins !== nm.resultPins && om.resultPins != nm.resultPins,
                hidePoi = old.hidePoiAt != new.hidePoiAt,
                businesses = old.showBusinesses != new.showBusinesses,
                houseNumbers = old.showHouseNumbers != new.showHouseNumbers,
                padding = old.contentPadding != new.contentPadding,
                gestures = old.gesturesEnabled != new.gesturesEnabled,
                userMarkers = om.userMarkers !== nm.userMarkers && om.userMarkers != nm.userMarkers,
                saved = om.savedPins !== nm.savedPins && om.savedPins != nm.savedPins,
                radars = om.radars !== nm.radars && om.radars != nm.radars,
            )
        }
    }
}

/** Lo que determina el bitmap de una burbuja de tiempo: si no cambia, no se vuelve a dibujar. */
internal data class BubbleKey(val role: RouteRole, val mode: TravelMode, val text: String)

/** Burbujas de [routes] por id de imagen del estilo (`RouteFeatures.bubbleImageId`). */
internal fun bubbleKeys(routes: List<RouteDisplay>): Map<String, BubbleKey> =
    routes.mapNotNull { route ->
        route.bubble?.let { text -> RouteFeatures.bubbleImageId(route.id) to BubbleKey(route.role, route.mode, text) }
    }.toMap()

/** Burbujas que hay que dibujar (rutas nuevas o con otro texto/rol/modo) y las imágenes que sobran. */
internal data class BubbleUpdate(val draw: List<RouteDisplay>, val remove: List<String>)

internal fun bubbleUpdate(applied: Map<String, BubbleKey>, routes: List<RouteDisplay>): BubbleUpdate {
    val wanted = bubbleKeys(routes)
    val draw = routes.filter { route ->
        val id = RouteFeatures.bubbleImageId(route.id)
        val key = wanted[id]
        key != null && applied[id] != key
    }
    return BubbleUpdate(draw = draw, remove = applied.keys.filter { it !in wanted })
}

/**
 * Punto focal de la cámara (brief §7.3/§9.5: en navegación, la flecha al 70 % de alto). MapLibre centra el objetivo en
 * el rectángulo que queda dentro del padding, así que se añade margen arriba (foco por debajo del centro) o abajo.
 * El foco se mide sobre el área útil (la vista menos [content]: hojas, tiras del coche), centrado en X.
 */
internal object CameraFocus {
    fun padding(content: PaddingPx, viewHeightPx: Int, focalY: Float): PaddingPx {
        val usable = (viewHeightPx - content.top - content.bottom).coerceAtLeast(0)
        val extra = ((2f * focalY - 1f) * usable).roundToInt()
        return if (extra >= 0) content.copy(top = content.top + extra) else content.copy(bottom = content.bottom - extra)
    }

    fun focalYOf(mode: FollowMode): Float = when (mode) {
        is FollowMode.RumboArriba -> mode.focalY
        else -> 0.5f
    }
}
