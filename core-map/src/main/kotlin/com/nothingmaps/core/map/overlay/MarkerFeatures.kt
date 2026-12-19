package com.nothingmaps.core.map.overlay

import com.google.gson.JsonObject
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.model.PoiCategory
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * `MapMarkers` (plan §2.8) -> GeoJSON de las fuentes `markers` y `results` (brief §7.3, plan §2.8: capas
 * `puck-accuracy`/`puck-cone`/`puck`/`nav-arrow`/`dest-pin` sobre `markers`, `result-pins` sobre `results`).
 * Pura: sin Android.
 */
object MarkerFeatures {
    /** Fuente `markers`: puck, flecha de navegacion, destino y punto marcado. */
    fun markers(markers: MapMarkers, staticDestination: Boolean): FeatureCollection =
        FeatureCollection.fromFeatures(lead(markers) + fixed(markers, staticDestination))

    /** Puck y flecha: lo unico de `markers` que se repinta en cada fotograma mientras se mueven. */
    fun lead(markers: MapMarkers): List<Feature> {
        val features = mutableListOf<Feature>()
        markers.puck?.let { puck ->
            val properties = JsonObject().apply {
                addProperty("kind", "puck")
                addProperty("lat", puck.position.lat)
                addProperty("accuracy_m", puck.accuracyM)
                puck.headingDeg?.let { addProperty("heading", it) }
            }
            features += Feature.fromGeometry(Point.fromLngLat(puck.position.lon, puck.position.lat), properties)
        }
        markers.navArrow?.let { arrow ->
            val properties = JsonObject().apply {
                addProperty("kind", "nav-arrow")
                addProperty("bearing", arrow.bearingDeg)
            }
            features += Feature.fromGeometry(Point.fromLngLat(arrow.position.lon, arrow.position.lat), properties)
        }
        return features
    }

    /** Origen, destino y punto marcado: solo cambian cuando cambia la escena (se guardan hechos entre fotogramas). */
    fun fixed(markers: MapMarkers, staticDestination: Boolean): List<Feature> {
        val features = mutableListOf<Feature>()
        markers.origin?.let { origin ->
            // `kind=puck` sin `accuracy_m` ni `heading`: la capa `puck` pinta solo el disco; `puck-accuracy` y
            // `puck-cone` lo filtran fuera. Sin tocar el estilo.
            val properties = JsonObject().apply { addProperty("kind", "puck") }
            features += Feature.fromGeometry(Point.fromLngLat(origin.lon, origin.lat), properties)
        }
        markers.destination?.let { dest ->
            // Minimapas (modo estatico): disco, brief §7.3 "Punto de destino en miniaturas". En el mapa
            // interactivo, el pin rojo completo.
            val kind = if (staticDestination) "dest-dot" else "dest"
            val properties = JsonObject().apply { addProperty("kind", kind) }
            features += Feature.fromGeometry(Point.fromLngLat(dest.lon, dest.lat), properties)
        }
        markers.marked?.let { marked ->
            val properties = JsonObject().apply { addProperty("kind", "marked") }
            features += Feature.fromGeometry(Point.fromLngLat(marked.lon, marked.lat), properties)
        }
        return features
    }

    /**
     * Fuente `user-markers` (D-45): Point `{id, icon, label?, selected}`. El seleccionado va el último para que se
     * pinte encima de los demás (además de `symbol-sort-key`).
     */
    fun userMarkers(markers: MapMarkers): FeatureCollection {
        val features = markers.userMarkers.sortedBy { it.selected }.map { pin ->
            val properties = JsonObject().apply {
                addProperty("id", pin.id)
                addProperty("icon", pin.iconKey)
                pin.label?.takeIf { it.isNotBlank() }?.let { addProperty("label", it) }
                addProperty("selected", pin.selected)
            }
            Feature.fromGeometry(Point.fromLngLat(pin.position.lon, pin.position.lat), properties)
        }
        return FeatureCollection.fromFeatures(features)
    }

    /** Fuente `saved` (§6 capa 22): Point `{id, name?, kind: fav|casa|trabajo}`. */
    fun saved(markers: MapMarkers): FeatureCollection {
        val features = markers.savedPins.map { pin ->
            val properties = JsonObject().apply {
                addProperty("id", pin.placeId)
                pin.name?.takeIf { it.isNotBlank() }?.let { addProperty("name", it) }
                addProperty("kind", pin.kind.styleKey())
            }
            Feature.fromGeometry(Point.fromLngLat(pin.position.lon, pin.position.lat), properties)
        }
        return FeatureCollection.fromFeatures(features)
    }

    /** Fuente `radars` (F10): Point sin propiedades; un solo icono para fijos, tramos y semáforos. */
    fun radars(markers: MapMarkers): FeatureCollection =
        FeatureCollection.fromFeatures(markers.radars.map { Feature.fromGeometry(Point.fromLngLat(it.position.lon, it.position.lat)) })

    /** Fuente `results`: pines de resultados de busqueda/categoria. */
    fun results(markers: MapMarkers): FeatureCollection {
        val features = markers.resultPins.map { pin ->
            val properties = JsonObject().apply {
                addProperty("placeId", pin.placeId)
                addProperty("category", pin.category.styleKey())
            }
            Feature.fromGeometry(Point.fromLngLat(pin.position.lon, pin.position.lat), properties)
        }
        return FeatureCollection.fromFeatures(features)
    }
}

/** `kind` de la fuente `saved`: `saved-star` | `saved-casa` | `saved-trabajo` en el estilo. */
internal fun SavedPinKind.styleKey(): String = when (this) {
    SavedPinKind.FAVORITO -> "fav"
    SavedPinKind.CASA -> "casa"
    SavedPinKind.TRABAJO -> "trabajo"
}

/**
 * `PoiCategory.CASTILLO` -> `"castillo"`: mismo nombre que el sprite `poi-castillo(-on)` (§2.1). Las categorías sin
 * sprite propio reutilizan uno existente (el cliente no quiere iconos nuevos), igual que en `NIcons.poi` y que el
 * `icon-image` de las capas `pois`: bares → restaurante, tiendas → mercado (carrito), bancos y monumentos → museo,
 * alojamiento → ayuntamiento.
 */
internal fun PoiCategory.styleKey(): String = when (this) {
    PoiCategory.BAR -> "restaurante"
    PoiCategory.TIENDA -> "mercado"
    PoiCategory.BANCO, PoiCategory.MONUMENTO -> "museo"
    PoiCategory.HOTEL -> "ayuntamiento"
    else -> name.lowercase()
}
