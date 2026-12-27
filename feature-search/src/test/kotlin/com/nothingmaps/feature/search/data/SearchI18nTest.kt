package com.nothingmaps.feature.search.data

import com.nothingmaps.core.i18n.Lang
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Palabras de categoría, etiquetas y siglos en inglés y portugués (el español está en sus tests de siempre). */
class SearchI18nTest {

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun categorias_en_ingles_sin_perder_el_espanol() = inLang(Lang.EN) {
        val a = SearchQueryAnalysis("x")
        assertEquals("amenity:pharmacy", a.categoryOf("Pharmacy")?.osmTag)
        assertEquals("amenity:fuel", a.categoryOf("gas station")?.osmTag)
        assertEquals("gas station", a.categoryOf("petrol station")?.word)
        assertEquals("amenity:place_of_worship", a.categoryOf("churches")?.osmTag)
        assertEquals("farmacia", a.categoryOf("farmacia")?.word)
        assertNull(a.categoryOf("pharmacy boots"))
    }

    @Test
    fun categorias_y_calles_en_portugues() = inLang(Lang.PT) {
        val a = SearchQueryAnalysis("x")
        assertEquals("amenity:fuel", a.categoryOf("Posto de gasolina")?.osmTag)
        assertEquals("amenity:place_of_worship", a.categoryOf("igreja")?.osmTag)
        assertEquals("tourism:museum", a.categoryOf("museu")?.osmTag)
        assertTrue(SearchQueryAnalysis("rua augusta lisboa").looksLikeStreet)
    }

    @Test
    fun en_espanol_no_entran_las_otras_lenguas() = inLang(Lang.ES) {
        assertNull(SearchQueryAnalysis("x").categoryOf("pharmacy"))
        assertNull(SearchQueryAnalysis("x").categoryOf("mercado"))
    }

    @Test
    fun etiquetas_y_siglo_por_idioma() {
        val church = mapOf("amenity" to "place_of_worship", "religion" to "christian")
        inLang(Lang.EN) {
            assertEquals("Church", OsmTagsMapper.categoryLabel(church))
            assertEquals("16TH CENTURY", OsmTagsMapper.century("1565"))
            assertEquals("21ST CENTURY", OsmTagsMapper.century("2001"))
            assertEquals("11TH CENTURY", OsmTagsMapper.century("C11"))
            assertEquals("Italian · Pizza", OsmTagsMapper.cuisine("italian;pizza"))
        }
        inLang(Lang.PT) {
            assertEquals("Igreja", OsmTagsMapper.categoryLabel(church))
            assertEquals("SÉCULO XVI", OsmTagsMapper.century("1565"))
            assertEquals("Frutos do mar", OsmTagsMapper.cuisine("seafood"))
        }
        inLang(Lang.ES) {
            assertEquals("Iglesia", OsmTagsMapper.categoryLabel(church))
            assertEquals("SIGLO XVI", OsmTagsMapper.century("1565"))
        }
    }
}
