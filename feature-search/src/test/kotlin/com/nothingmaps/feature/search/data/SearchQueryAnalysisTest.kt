package com.nothingmaps.feature.search.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PlaceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchQueryAnalysisTest {

    private val nira = LatLng(37.25, -1.86)

    private fun fact(name: String, vararg localities: String, kind: PlaceKind = PlaceKind.POI, at: LatLng = nira) =
        ResultFacts(kind, name, at, localities.toList())

    @Test
    fun normaliza_tildes_mayusculas_y_signos() {
        assertEquals("cafeteria la habana", normalizeText("  Cafetería «La Habana» "))
        assertEquals("purisima concepcion", normalizeText("Purísima  Concepción"))
    }

    @Test
    fun reconoce_palabras_genericas_de_categoria_en_singular_y_plural() {
        val a = SearchQueryAnalysis("x")
        assertEquals("amenity:place_of_worship", a.categoryOf("Iglesia")?.osmTag)
        assertEquals("amenity:place_of_worship", a.categoryOf("iglesias")?.osmTag)
        assertEquals("amenity:pharmacy", a.categoryOf("Farmacia")?.osmTag)
        assertEquals("amenity:fuel", a.categoryOf("gasolinera")?.osmTag)
        assertEquals("amenity:cafe", a.categoryOf("cafetería")?.osmTag)
        assertEquals("shop:supermarket", a.categoryOf("Supermercado")?.osmTag)
        assertEquals("amenity:bar", a.categoryOf("bar")?.osmTag)
        assertNull(a.categoryOf("movistar"))
        assertNull(a.categoryOf("iglesia de santa maria"))
    }

    @Test
    fun la_categoria_acepta_etiquetas_equivalentes() {
        val iglesia = SearchQueryAnalysis("x").categoryOf("iglesia")!!
        assertTrue(iglesia.accepts("amenity", "place_of_worship"))
        assertTrue(iglesia.accepts("building", "church"))
        assertFalse(iglesia.accepts("highway", "residential"))
    }

    @Test
    fun localidad_al_final_viene_de_city_de_los_resultados() {
        val a = SearchQueryAnalysis("puertas de nira")
        val locality = a.findLocality(listOf(fact("Puertas de Nira", "Nira"), fact("Otra", "Almería")))
        assertNotNull(locality)
        assertEquals("nira", locality.name)
        assertEquals("puertas", a.withoutLocality(locality))
    }

    @Test
    fun localidad_al_principio_y_de_dos_palabras() {
        val first = SearchQueryAnalysis("nira farmacia")
        val l1 = first.findLocality(listOf(fact("Farmacia X", "Nira")))!!
        assertEquals("nira", l1.name)
        assertEquals("farmacia", first.withoutLocality(l1))

        val two = SearchQueryAnalysis("bar los gallardos")
        val l2 = two.findLocality(listOf(fact("Bar Y", "Los Gallardos")))!!
        assertEquals("los gallardos", l2.name)
        assertEquals("bar", two.withoutLocality(l2))
    }

    @Test
    fun una_localidad_con_sufijo_cuenta_nira_playa_es_nira() {
        val a = SearchQueryAnalysis("movistar nira")
        val l = a.findLocality(listOf(fact("Movistar", "Nira Playa", "Costa Laguna")))
        assertEquals("nira", l?.name)
    }

    @Test
    fun usa_la_posicion_de_la_propia_localidad_si_viene_como_resultado() {
        val town = LatLng(37.2467, -1.8606)
        val a = SearchQueryAnalysis("iglesia nira")
        val l = a.findLocality(
            listOf(
                fact("Iglesia X", "Nira", at = LatLng(37.30, -1.90)),
                fact("Nira", kind = PlaceKind.LOCALIDAD, at = town),
            ),
        )!!
        assertEquals(town, l.position)
    }

    @Test
    fun sin_coincidencia_no_hay_localidad() {
        val a = SearchQueryAnalysis("porteña nira")
        assertNull(a.findLocality(listOf(fact("Basura", "Houston"), fact("Otra", "Lisboa"))))
    }

    @Test
    fun una_sola_palabra_o_una_direccion_no_buscan_localidad() {
        assertNull(SearchQueryAnalysis("nira").findLocality(listOf(fact("Nira", "Nira"))))
        val street = SearchQueryAnalysis("calle mayor nira")
        assertTrue(street.looksLikeStreet)
        assertNull(street.findLocality(listOf(fact("Calle", "Nira"))))
    }

    @Test
    fun palabras_de_relleno_o_cortas_no_son_localidad() {
        val a = SearchQueryAnalysis("bar de la")
        assertNull(a.findLocality(listOf(fact("Bar", "La"))))
    }
}
