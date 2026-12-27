package com.nothingmaps.core.map.overlay

import com.google.gson.JsonObject
import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * `RouteDisplay` (plan §2.8) -> GeoJSON de la fuente `routes` (brief §6 #19, plan §2.8): una `LineString`
 * por tramo (`main`/`alt`/`traveled`, filtradas en el estilo por `mode`/`role`, D-09) y un `Point`
 * `kind=bubble` por burbuja de tiempo (capa `route-bubbles`, brief §5). Pura: solo depende de
 * `org.maplibre.geojson`/gson (sin Android), asi que el corte recorrido/restante y la posicion de la
 * burbuja se pueden testear en JVM.
 */
object RouteFeatures {
    /** Fraccion de la longitud de la ruta donde se ancla la burbuja de tiempo (brief §5: "45-60 %"). */
    const val BUBBLE_FRACTION = 0.5

    /** Id del sprite dinamico (`Style.addImage`) que dibuja el bitmap de la burbuja de esta ruta. */
    fun bubbleImageId(routeId: String): String = "bubble-$routeId"

    fun build(routes: List<RouteDisplay>): FeatureCollection {
        val features = mutableListOf<Feature>()
        for (route in routes) {
            if (route.geometry.size < 2) continue
            val lineColor = route.lineColorArgb
            if (lineColor != null) {
                features += transitFeatures(route, lineColor)
                continue
            }
            val geometry = RouteGeometry(route.geometry)
            val modeKey = route.mode.styleKey()
            val traveledM = route.traveledM
            if (route.role == RouteRole.PRINCIPAL && traveledM != null && traveledM > 0.0 && traveledM < geometry.lengthM) {
                val (traveled, remaining) = geometry.split(traveledM)
                features += lineFeature(route.id, modeKey, "traveled", traveled)
                features += lineFeature(route.id, modeKey, "main", remaining)
            } else {
                val role = if (route.role == RouteRole.PRINCIPAL) "main" else "alt"
                features += lineFeature(route.id, modeKey, role, route.geometry)
            }
            route.bubble?.let { text -> features += bubbleFeature(route, geometry, text) }
        }
        return FeatureCollection.fromFeatures(features)
    }

    /** Modo del estilo de un tramo de transporte público (capas `route-linea-*`). */
    const val TRANSIT_MODE = "linea"

    /**
     * Tramo en vehículo de una ruta en transporte público: la línea con su color (`mode=linea`, `color`) y un
     * `Point` `kind=parada` en la subida y otro en la bajada (capa `route-linea-paradas`).
     */
    private fun transitFeatures(route: RouteDisplay, colorArgb: Int): List<Feature> {
        val hex = colorHex(colorArgb)
        val line = lineFeature(route.id, TRANSIT_MODE, "main", route.geometry).also { it.addStringProperty("color", hex) }
        val stops = listOf(route.geometry.first(), route.geometry.last()).map { p ->
            val properties = JsonObject().apply {
                addProperty("id", route.id)
                addProperty("kind", "parada")
                addProperty("color", hex)
            }
            Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat), properties)
        }
        return listOf(line) + stops
    }

    /** «#RRGGBB» de un ARGB (el alfa no cuenta: las líneas se pintan opacas). */
    internal fun colorHex(argb: Int): String = String.format(java.util.Locale.ROOT, "#%06X", argb and 0xFFFFFF)

    private fun lineFeature(routeId: String, modeKey: String, role: String, points: List<LatLng>): Feature {
        val line = LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })
        val properties = JsonObject().apply {
            addProperty("id", routeId)
            addProperty("mode", modeKey)
            addProperty("role", role)
        }
        return Feature.fromGeometry(line, properties)
    }

    private fun bubbleFeature(route: RouteDisplay, geometry: RouteGeometry, text: String): Feature {
        // Principal y alternativa en puntos distintos de su recorrido para que las burbujas no se pisen.
        val fraction = if (route.role == com.nothingmaps.core.map.RouteRole.PRINCIPAL) BUBBLE_FRACTION + 0.08 else BUBBLE_FRACTION - 0.18
        val atM = geometry.lengthM * fraction
        val point = geometry.pointAt(atM)
        val bearing = geometry.bearingAt(atM)
        val properties = JsonObject().apply {
            addProperty("id", route.id)
            addProperty("kind", "bubble")
            addProperty("mode", route.mode.styleKey())
            addProperty("role", if (route.role == RouteRole.PRINCIPAL) "main" else "alt")
            addProperty("text", text)
            addProperty("image", bubbleImageId(route.id))
            addProperty("anchor", anchorFor(bearing))
        }
        return Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat), properties)
    }

    /**
     * Esquina de la burbuja que queda fija junto a la linea, opuesta al lado hacia el que se extiende
     * el globo (brief §5: "se ancla la esquina opuesta a la linea"). Aproximacion por cuadrante de rumbo:
     * gira la esquina de anclaje segun hacia donde avanza la ruta en ese punto.
     */
    internal fun anchorFor(bearingDeg: Float): String {
        val b = ((bearingDeg % 360) + 360) % 360
        return when {
            b < 90 -> "bottom-left"
            b < 180 -> "top-left"
            b < 270 -> "top-right"
            else -> "bottom-right"
        }
    }
}

internal fun TravelMode.styleKey(): String = when (this) {
    TravelMode.COCHE -> "coche"
    TravelMode.PIE -> "pie"
    TravelMode.BICI -> "bici"
}
