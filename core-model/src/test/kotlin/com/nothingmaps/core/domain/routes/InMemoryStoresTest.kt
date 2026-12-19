package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.RouteSelection
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InMemoryRouteSelectionStoreTest {
    @Test
    fun set_publica_la_seleccion_en_el_stateflow() {
        val store = InMemoryRouteSelectionStore()
        assertNull(store.selection.value)

        val route = Route(
            id = "r", mode = TravelMode.PIE,
            origin = Waypoint(LatLng(37.1524, -1.8945), "Olmar"),
            destination = Waypoint(LatLng(37.2436, -1.8591), "Nira"),
            geometry = listOf(LatLng(37.1524, -1.8945), LatLng(37.2436, -1.8591)),
            lengthM = 1_000.0, durationS = 600.0,
            legs = listOf(Leg(1_000.0, 600.0, 0..0)), maneuvers = emptyList(),
        )
        val selection = RouteSelection(route, emptyList(), "Nira")
        store.set(selection)

        assertEquals(selection, store.selection.value)
    }
}

class InMemoryPlaceCacheTest {
    @Test
    fun put_y_get_por_id() {
        val cache = InMemoryPlaceCache()
        val place = Place(id = "osm:W1", name = "Castillo", position = LatLng(37.1524, -1.8945), kind = PlaceKind.POI)

        cache.put(place)

        assertEquals(place, cache.get("osm:W1"))
        assertNull(cache.get("osm:W2"))
    }
}
