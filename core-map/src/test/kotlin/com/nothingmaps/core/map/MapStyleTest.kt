package com.nothingmaps.core.map

import com.nothingmaps.core.i18n.Lang
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapStyleTest {

    private val styleText: String by lazy {
        val candidates = listOf("src/main/assets/style/nothing-dark.json", "core-map/src/main/assets/style/nothing-dark.json")
        File(candidates.first { File(it).exists() }).readText()
    }

    @Test
    fun en_espanol_el_estilo_no_se_toca() {
        assertNull(mapNameField(Lang.ES))
    }

    @Test
    fun en_ingles_y_portugues_los_nombres_del_mapa_cambian_de_campo() {
        assertEquals("name:en", mapNameField(Lang.EN))
        assertEquals("name:pt", mapNameField(Lang.PT))
        assertEquals("name:pt", mapNameField(Lang.PT_PT))
        val uses = Regex("\"name:es\"").findAll(styleText).count()
        assertTrue(uses > 0, "el estilo ya no usa name:es: revisar MapStyle.kt")
        val english = localizedStyleJson(styleText, "name:en")
        assertFalse(english.contains("\"name:es\""))
        assertEquals(uses, Regex("\"name:en\"").findAll(english).count())
        // Solo cambia ese campo: mismo tamaño salvo nada (es/en miden igual) y el resto idéntico.
        assertEquals(styleText.replace("\"name:es\"", "\"name:en\""), english)
    }

    @Test
    fun el_estilo_pide_las_teselas_troceadas_hasta_z17() {
        // La fuente del estilo generado es el TileJSON de OpenFreeMap, una sola vez y sin marca.
        assertEquals(1, Regex(Regex.escape("\"$TILEJSON_URL\"")).findAll(styleText).count(), "revisar MapStyle.kt: ha cambiado la fuente")
        val sliced = slicedStyleJson(styleText)
        assertFalse(sliced.contains("\"$TILEJSON_URL\""))
        assertTrue(sliced.contains("\"https://tiles.openfreemap.org/planet?nm_maxzoom=17\""))
        // Y nada más cambia.
        assertEquals(styleText, sliced.replace("?nm_maxzoom=17", ""))
    }
}
