package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceIdsTest {

    @Test
    fun geo_con_5_decimales_y_punto_decimal_fijo() {
        assertEquals("geo:37.15240,-1.89450", PlaceIds.geo(LatLng(37.1524, -1.8945)))
        assertEquals("geo:0.00000,0.00000", PlaceIds.geo(LatLng(0.0, 0.0)))
    }

    @Test
    fun geo_redondea_a_5_decimales() {
        assertEquals("geo:37.15243,-1.89446", PlaceIds.geo(LatLng(37.152426, -1.894456)))
    }

    @Test
    fun isMarker_y_markerId() {
        assertTrue(PlaceIds.isMarker("mk:abc-123"))
        assertEquals("abc-123", PlaceIds.markerId("mk:abc-123"))
        assertFalse(PlaceIds.isMarker("osm:N123"))
        assertNull(PlaceIds.markerId("osm:N123"))
        assertFalse(PlaceIds.isMarker("geo:37.00000,-1.00000"))
    }
}
