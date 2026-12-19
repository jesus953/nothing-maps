package com.nothingmaps.core.domain.place

import com.nothingmaps.core.model.PoiCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OsmPoiTest {

    @Test
    fun negocios_a_categoria_y_etiqueta_en_espanol() {
        assertEquals(PoiCategory.TIENDA, OsmPoi.categoryFor("shop", "telecommunication"))
        assertEquals("Telecomunicaciones", OsmPoi.labelFor("shop", "telecommunication"))
        assertEquals(PoiCategory.TIENDA, OsmPoi.categoryFor("shop", "clothes"))
        assertEquals("Tienda de ropa", OsmPoi.labelFor("shop", "clothes"))
        assertEquals("Panadería", OsmPoi.labelFor("shop", "bakery"))
        assertEquals("Ferretería", OsmPoi.labelFor("shop", "hardware"))
        assertEquals(PoiCategory.SUPER, OsmPoi.categoryFor("shop", "supermarket"))
        assertEquals(PoiCategory.BAR, OsmPoi.categoryFor("amenity", "pub"))
        assertEquals("Pub", OsmPoi.labelFor("amenity", "pub"))
        assertEquals("Heladería", OsmPoi.labelFor("amenity", "ice_cream"))
        assertEquals("Comida rápida", OsmPoi.labelFor("amenity", "fast_food"))
        assertEquals(PoiCategory.BANCO, OsmPoi.categoryFor("amenity", "bank"))
        assertEquals("Cajero automático", OsmPoi.labelFor("amenity", "atm"))
        assertEquals(PoiCategory.HOTEL, OsmPoi.categoryFor("tourism", "hotel"))
        assertEquals("Hotel", OsmPoi.labelFor("tourism", "hotel"))
    }

    @Test
    fun emblematicos_a_categoria_y_etiqueta_en_espanol() {
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("historic", "monument"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("historic", "memorial"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("historic", "ruins"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("historic", "archaeological_site"))
        assertEquals("Yacimiento arqueológico", OsmPoi.labelFor("historic", "archaeological_site"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("tourism", "attraction"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("tourism", "artwork"))
        assertEquals(PoiCategory.MONUMENTO, OsmPoi.categoryFor("man_made", "lighthouse"))
        assertEquals("Faro", OsmPoi.labelFor("man_made", "lighthouse"))
        assertEquals(PoiCategory.IGLESIA, OsmPoi.categoryFor("amenity", "place_of_worship"))
        assertEquals(PoiCategory.CASTILLO, OsmPoi.categoryFor("historic", "castle"))
        assertEquals(PoiCategory.MIRADOR, OsmPoi.categoryFor("tourism", "viewpoint"))
        assertEquals(PoiCategory.PLAYA, OsmPoi.categoryFor("natural", "beach"))
    }

    @Test
    fun sin_traduccion_cae_a_la_etiqueta_de_la_categoria_y_lo_desconocido_es_lugar() {
        assertEquals("Café", OsmPoi.defaultLabel(PoiCategory.CAFE))
        assertEquals("Lugar", OsmPoi.labelFor("amenity", "inventado"))
        assertEquals(PoiCategory.OTRO, OsmPoi.categoryFor("amenity", "inventado"))
    }

    @Test
    fun man_made_solo_cuenta_si_es_un_hito() {
        assertTrue(OsmPoi.isPoi("man_made", "lighthouse"))
        assertFalse(OsmPoi.isPoi("man_made", "pier"))
        assertTrue(OsmPoi.isPoi("shop", "anything"))
        assertFalse(OsmPoi.isPoi("highway", "residential"))
        assertFalse(OsmPoi.isPoi(null, null))
    }

    @Test
    fun todas_las_categorias_tienen_etiqueta() {
        PoiCategory.entries.forEach { assertTrue(OsmPoi.defaultLabel(it).isNotBlank()) }
    }
}
