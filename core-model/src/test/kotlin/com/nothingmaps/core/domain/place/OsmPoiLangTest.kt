package com.nothingmaps.core.domain.place

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.PoiCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OsmPoiLangTest {

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun todas_las_etiquetas_existen_en_los_tres_idiomas() {
        assertEquals(OsmPoi.LABELS_ES.keys, OsmPoi.LABELS_EN.keys)
        assertEquals(OsmPoi.LABELS_ES.keys, OsmPoi.LABELS_PT.keys)
        assertTrue(OsmPoi.LABELS_ES.keys.containsAll(OsmPoi.LABELS_PT_PT.keys))
        (OsmPoi.LABELS_EN.values + OsmPoi.LABELS_PT.values + OsmPoi.LABELS_PT_PT.values).forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun etiquetas_en_ingles() = inLang(Lang.EN) {
        assertEquals("Bakery", OsmPoi.labelFor("shop", "bakery"))
        assertEquals("Gas station", OsmPoi.labelFor("amenity", "fuel"))
        assertEquals("Bus stop", OsmPoi.labelFor("highway", "bus_stop"))
        assertEquals("Shop", OsmPoi.labelFor("shop", "unknown_value"))
        assertEquals("Place", OsmPoi.defaultLabel(PoiCategory.OTRO))
    }

    @Test
    fun etiquetas_en_portugues_de_brasil_y_portugal() {
        inLang(Lang.PT) {
            assertEquals("Padaria", OsmPoi.labelFor("shop", "bakery"))
            assertEquals("Ponto de ônibus", OsmPoi.labelFor("highway", "bus_stop"))
            assertEquals("Ônibus", OsmPoi.defaultLabel(PoiCategory.BUS))
        }
        inLang(Lang.PT_PT) {
            assertEquals("Padaria", OsmPoi.labelFor("shop", "bakery")) // igual que en Brasil
            assertEquals("Paragem de autocarro", OsmPoi.labelFor("highway", "bus_stop"))
            assertEquals("Autocarro", OsmPoi.defaultLabel(PoiCategory.BUS))
            assertEquals("Bomba de gasolina", OsmPoi.labelFor("amenity", "fuel"))
        }
    }

    @Test
    fun espanol_igual_que_siempre() = inLang(Lang.ES) {
        assertEquals("Panadería", OsmPoi.labelFor("shop", "bakery"))
        assertEquals("Súper", OsmPoi.defaultLabel(PoiCategory.SUPER))
    }
}
