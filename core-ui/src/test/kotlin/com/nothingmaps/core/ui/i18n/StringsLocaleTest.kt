package com.nothingmaps.core.ui.i18n

import com.nothingmaps.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** `values` = inglés, `values-es`, `values-pt` (Brasil) y `values-pt-rPT` (solo lo que Portugal dice distinto). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StringsLocaleTest {

    private fun s(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun espanol_por_defecto_en_las_pruebas() {
        assertEquals("Buscar aquí", s(R.string.search_placeholder))
        assertEquals("Tu ubicación", s(R.string.your_location))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun ingles() {
        assertEquals("Search here", s(R.string.search_placeholder))
        assertEquals("Your location", s(R.string.your_location))
        assertEquals("Saved to Favorites", s(R.string.saved_added_to_favorites))
    }

    @Test
    @Config(qualifiers = "de-rDE")
    fun otro_idioma_cae_en_ingles() {
        assertEquals("Directions", s(R.string.saved_directions))
    }

    @Test
    @Config(qualifiers = "pt-rBR")
    fun portugues_de_brasil() {
        assertEquals("Pesquisar aqui", s(R.string.search_placeholder))
        assertEquals("Sua localização", s(R.string.your_location))
        assertEquals("Salvar", s(R.string.saved_save))
    }

    @Test
    @Config(qualifiers = "pt-rPT")
    fun portugues_de_portugal_con_respaldo_de_brasil() {
        assertEquals("A tua localização", s(R.string.your_location))
        assertEquals("Guardar", s(R.string.saved_save))
        assertEquals("Pesquisar aqui", s(R.string.search_placeholder)) // no cambia: sale de values-pt
        assertEquals("O meu carro", s(R.string.mk_mi_coche))
    }
}
