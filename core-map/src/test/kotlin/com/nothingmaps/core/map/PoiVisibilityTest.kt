package com.nothingmaps.core.map

import com.nothingmaps.core.map.overlay.styleKey
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PoiVisibilityTest {

    private val styleText: String by lazy {
        // El test corre con el directorio del módulo como directorio de trabajo.
        val candidates = listOf("src/main/assets/style/nothing-dark.json", "core-map/src/main/assets/style/nothing-dark.json")
        File(candidates.first { File(it).exists() }).readText()
    }

    private fun metadataList(key: String): List<String> {
        val match = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL).find(styleText)
        assertNotNull(match, "falta $key en el metadata del estilo (regenerar con tools/style-preview/build-style.mjs)")
        return Regex("\"([^\"]+)\"").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    @Test
    fun las_listas_de_kotlin_coinciden_con_las_que_genera_el_estilo() {
        assertEquals(PoiVisibility.ALWAYS_CLASSES, metadataList("nm:poi-siempre-clases"))
        assertEquals(PoiVisibility.ALWAYS_SUBCLASSES, metadataList("nm:poi-siempre-subclases"))
    }

    @Test
    fun los_emblematicos_estan_siempre_visibles_y_los_negocios_no() {
        val always = PoiVisibility.ALWAYS_CLASSES
        // Emblemáticos que pide el cliente: iglesias, castillos, museos, miradores, monumentos, playas, parques.
        listOf("place_of_worship", "castle", "museum", "monument", "attraction", "beach", "park", "art_gallery")
            .forEach { assertTrue(it in always, "$it debe verse siempre") }
        assertTrue("viewpoint" in PoiVisibility.ALWAYS_SUBCLASSES)
        assertTrue("ruins" in PoiVisibility.ALWAYS_SUBCLASSES)
        // Negocios: tiendas, bares, restaurantes, cafés, bancos, hoteles, servicios.
        listOf("shop", "clothing_store", "grocery", "bar", "beer", "restaurant", "fast_food", "cafe", "bakery", "ice_cream", "bank", "atm",
            "lodging", "pharmacy", "fuel", "hairdresser", "office")
            .forEach { assertFalse(it in always, "$it es un negocio y debe ocultarse") }
    }

    @Test
    fun el_filtro_es_un_match_por_class_y_luego_por_subclass() {
        val json = PoiVisibility.hideBusinessesJson()
        assertTrue(json.startsWith("[\"match\",[\"get\",\"class\"],[\"castle\""))
        assertTrue(json.contains("[\"match\",[\"get\",\"subclass\"],[\"viewpoint\""))
        assertTrue(json.endsWith(",true,false]]"))
    }

    @Test
    fun cada_clase_con_icono_cae_en_una_categoria_coherente_con_el_ajuste() {
        // Todo lo que NO está en la lista de siempre visibles tiene categoría de negocio (o genérica) al tocarlo.
        assertEquals(PoiCategory.TIENDA, poiCategoryFor("shop", "mobile_phone"))
        assertEquals(PoiCategory.TIENDA, poiCategoryFor("clothing_store", "clothes"))
        assertEquals(PoiCategory.BAR, poiCategoryFor("bar", "pub"))
        assertEquals(PoiCategory.BAR, poiCategoryFor("beer", "pub"))
        assertEquals(PoiCategory.BANCO, poiCategoryFor("bank", "bank"))
        assertEquals(PoiCategory.BANCO, poiCategoryFor("atm", "atm"))
        assertEquals(PoiCategory.HOTEL, poiCategoryFor("lodging", "hotel"))
        assertEquals(PoiCategory.MONUMENTO, poiCategoryFor("monument", "monument"))
        assertEquals(PoiCategory.MONUMENTO, poiCategoryFor("attraction", "attraction"))
        assertEquals(PoiCategory.MIRADOR, poiCategoryFor("attraction", "viewpoint"))
        assertEquals(PoiCategory.IGLESIA, poiCategoryFor("place_of_worship", "christian"))
        assertEquals(PoiCategory.RESTAURANTE, poiCategoryFor("restaurant", "restaurant"))
        assertNull(poiCategoryFor("bollard", "bollard"))
    }

    @Test
    fun el_transporte_publico_lleva_su_categoria_y_nunca_se_oculta() {
        // class/subclass reales de las teselas (Madrid Sol, Lisboa Baixa): el metro llega como railway/subway.
        assertEquals(PoiCategory.METRO, poiCategoryFor("railway", "subway"))
        assertEquals(PoiCategory.TREN, poiCategoryFor("railway", "station"))
        assertEquals(PoiCategory.TREN, poiCategoryFor("railway", "halt"))
        assertEquals(PoiCategory.TRANVIA, poiCategoryFor("railway", "tram_stop"))
        assertEquals(PoiCategory.FERRY, poiCategoryFor("ferry_terminal", "ferry_terminal"))
        assertEquals(PoiCategory.TELEFERICO, poiCategoryFor("aerialway", "station"))
        assertEquals(PoiCategory.METRO, poiCategoryFor("entrance", "subway_entrance"))
        assertEquals(PoiCategory.TREN, poiCategoryFor("entrance", "train_station_entrance"))
        assertEquals(PoiCategory.BUS, poiCategoryFor("bus", "bus_stop"))
        // Una subclase `station` de otra clase no es una estación de tren.
        assertNull(poiCategoryFor("bollard", "station"))
        assertTrue(PoiVisibility.ALWAYS_CLASSES.containsAll(listOf("railway", "ferry_terminal", "aerialway", "bus")))
        assertTrue(PoiVisibility.ALWAYS_SUBCLASSES.containsAll(listOf("subway_entrance", "train_station_entrance")))
    }

    @Test
    fun la_escena_avisa_del_cambio_de_ajuste_sin_tocar_nada_mas() {
        val base = MapScene(hidePoiAt = LatLng(37.0, -1.0))
        val off = base.copy(showBusinesses = false)
        assertEquals(SceneChanges(businesses = true), SceneChanges.between(base, off))
        assertEquals(SceneChanges.NONE, SceneChanges.between(off, off.copy()))
    }

    @Test
    fun los_pines_de_resultados_de_las_categorias_nuevas_usan_sprites_que_existen() {
        val existing = setOf(
            "ayuntamiento", "bus", "cafe", "castillo", "colegio", "farmacia", "gasolinera", "iglesia", "mercado", "mirador",
            "museo", "parking", "parque", "playa", "restaurante", "salud", "super",
            "metro", "tren", "tranvia", "ferry", "teleferico",
        )
        val keys = PoiCategory.entries.filter { it != PoiCategory.OTRO }.map { it.styleKey() }
        assertTrue(keys.all { it in existing }, "styleKey sin sprite: ${keys.filter { it !in existing }}")
    }
}
