package com.nothingmaps.core.map.overlay

import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.SavedPin
import com.nothingmaps.core.map.SavedPinKind
import com.nothingmaps.core.map.UserMarkerPin
import com.nothingmaps.core.model.LatLng
import org.maplibre.geojson.Point
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkerFeaturesTest {

    @Test
    fun marcadoresPropiosConIconoNombreYSeleccionado() {
        val markers = MapMarkers(
            userMarkers = listOf(
                UserMarkerPin("mk:a", LatLng(37.1524, -1.8945), "corazon", "Fuente", selected = true),
                UserMarkerPin("mk:b", LatLng(37.1530, -1.8950), "punto", null),
                UserMarkerPin("mk:c", LatLng(37.1540, -1.8960), "cumbre", "  "),
            ),
        )
        val features = MarkerFeatures.userMarkers(markers).features()!!
        assertEquals(3, features.size)
        // El seleccionado, el último: se pinta encima de los demás.
        assertEquals(listOf("mk:b", "mk:c", "mk:a"), features.map { it.getStringProperty("id") })
        val selected = features.last()
        assertEquals("corazon", selected.getStringProperty("icon"))
        assertEquals("Fuente", selected.getStringProperty("label"))
        assertTrue(selected.getBooleanProperty("selected"))
        val point = selected.geometry() as Point
        assertEquals(37.1524, point.latitude(), 1e-9)
        assertEquals(-1.8945, point.longitude(), 1e-9)
        // Sin nombre (o en blanco): sin etiqueta.
        assertFalse(features[0].hasProperty("label"))
        assertFalse(features[1].hasProperty("label"))
        assertFalse(features[0].getBooleanProperty("selected"))
    }

    @Test
    fun guardadosConSuTipo() {
        val markers = MapMarkers(
            savedPins = listOf(
                SavedPin("osm:1", LatLng(37.0, -1.0), "Café Plaza", SavedPinKind.FAVORITO),
                SavedPin("osm:2", LatLng(37.1, -1.1), "Casa", SavedPinKind.CASA),
                SavedPin("geo:3", LatLng(37.2, -1.2), null, SavedPinKind.TRABAJO),
            ),
        )
        val features = MarkerFeatures.saved(markers).features()!!
        assertEquals(listOf("fav", "casa", "trabajo"), features.map { it.getStringProperty("kind") })
        assertEquals(listOf("osm:1", "osm:2", "geo:3"), features.map { it.getStringProperty("id") })
        assertEquals("Café Plaza", features[0].getStringProperty("name"))
        assertFalse(features[2].hasProperty("name"))
    }

    @Test
    fun sinMarcadoresLasFuentesQuedanVacias() {
        assertEquals(0, MarkerFeatures.userMarkers(MapMarkers()).features()!!.size)
        assertEquals(0, MarkerFeatures.saved(MapMarkers()).features()!!.size)
    }
}
