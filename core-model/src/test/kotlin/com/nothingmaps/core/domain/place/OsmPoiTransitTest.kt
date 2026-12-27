package com.nothingmaps.core.domain.place

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.PoiCategory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OsmPoiTransitTest {

    @AfterTest
    fun restaurar() { Lang.forced = null }

    @Test
    fun la_clave_sola_da_la_categoria_de_la_parada() {
        assertEquals(PoiCategory.TREN, OsmPoi.categoryFor("railway", "station"))
        assertEquals(PoiCategory.TREN, OsmPoi.categoryFor("railway", "halt"))
        assertEquals(PoiCategory.TRANVIA, OsmPoi.categoryFor("railway", "tram_stop"))
        assertEquals(PoiCategory.METRO, OsmPoi.categoryFor("railway", "subway_entrance"))
        assertEquals(PoiCategory.FERRY, OsmPoi.categoryFor("amenity", "ferry_terminal"))
        assertEquals(PoiCategory.TELEFERICO, OsmPoi.categoryFor("aerialway", "station"))
        // Las vías y los cables no son lugares.
        assertEquals(PoiCategory.OTRO, OsmPoi.categoryFor("railway", "rail"))
        assertEquals(PoiCategory.OTRO, OsmPoi.categoryFor("aerialway", "cable_car"))
    }

    @Test
    fun con_todas_las_etiquetas_se_distingue_el_metro_del_tren() {
        assertEquals(PoiCategory.METRO, OsmPoi.transitCategory(mapOf("railway" to "station", "station" to "subway")))
        assertEquals(PoiCategory.TREN, OsmPoi.transitCategory(mapOf("railway" to "station", "train" to "yes")))
        assertEquals(PoiCategory.TREN, OsmPoi.transitCategory(mapOf("railway" to "station", "subway" to "yes", "train" to "yes")))
        assertEquals(PoiCategory.TRANVIA, OsmPoi.transitCategory(mapOf("railway" to "station", "station" to "light_rail")))
        assertEquals(PoiCategory.TRANVIA, OsmPoi.transitCategory(mapOf("railway" to "tram_stop")))
        assertEquals(PoiCategory.BUS, OsmPoi.transitCategory(mapOf("highway" to "bus_stop")))
        assertEquals(PoiCategory.FERRY, OsmPoi.transitCategory(mapOf("amenity" to "ferry_terminal")))
        assertNull(OsmPoi.transitCategory(mapOf("amenity" to "cafe")))
    }

    @Test
    fun la_estacion_de_metro_no_dice_estacion_de_tren() {
        val metro = mapOf("railway" to "station", "station" to "subway")
        Lang.forced = Lang.ES
        assertEquals("Estación de metro", OsmPoi.transitLabel(metro))
        assertNull(OsmPoi.transitLabel(mapOf("railway" to "station")))
        assertEquals("Parada de tranvía", OsmPoi.labelFor("railway", "tram_stop"))
        assertEquals("Metro", OsmPoi.defaultLabel(PoiCategory.METRO))
        Lang.forced = Lang.EN
        assertEquals("Metro station", OsmPoi.transitLabel(metro))
        assertEquals("Tram stop", OsmPoi.labelFor("railway", "tram_stop"))
        assertEquals("Ferry terminal", OsmPoi.labelFor("amenity", "ferry_terminal"))
        Lang.forced = Lang.PT
        assertEquals("Estação de metrô", OsmPoi.transitLabel(metro))
        assertEquals("Trem", OsmPoi.defaultLabel(PoiCategory.TREN))
        Lang.forced = Lang.PT_PT
        assertEquals("Estação de metro", OsmPoi.transitLabel(metro))
        assertEquals("Comboio", OsmPoi.defaultLabel(PoiCategory.TREN))
        assertEquals("Paragem de elétrico", OsmPoi.labelFor("railway", "tram_stop"))
        // Sin variante propia de Portugal se usa la de Brasil.
        assertEquals("Estação de teleférico", OsmPoi.labelFor("aerialway", "station"))
    }

    @Test
    fun las_claves_de_parada_se_reconocen_para_casar_con_osm() {
        assertTrue(OsmPoi.isTransitTag("railway", "tram_stop"))
        assertTrue(OsmPoi.isTransitTag("highway", "bus_stop"))
        assertTrue(OsmPoi.isTransitTag("amenity", "ferry_terminal"))
        assertFalse(OsmPoi.isTransitTag("place", "square"))
        assertFalse(OsmPoi.isTransitTag("highway", "pedestrian"))
        assertTrue(OsmPoi.TRANSIT_CATEGORIES.containsAll(listOf(PoiCategory.BUS, PoiCategory.METRO, PoiCategory.FERRY)))
    }
}
