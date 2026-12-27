package com.nothingmaps.feature.saved.data

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.SavedListKind
import org.junit.Test
import kotlin.test.assertEquals

/** Las listas sembradas se guardan en español y se muestran en el idioma de la interfaz; lo renombrado no se toca. */
class DisplayListNameLangTest {

    private fun <T> withLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun listasSembradasEnCadaIdioma() {
        val fav = SavedListKind.FAVORITOS.name
        val ir = SavedListKind.QUIERO_IR.name
        withLang(Lang.ES) {
            assertEquals("Favoritos", displayListName("Favoritos", fav))
            assertEquals("Quiero ir", displayListName("Quiero ir", ir))
        }
        withLang(Lang.EN) {
            assertEquals("Favorites", displayListName("Favoritos", fav))
            assertEquals("Want to go", displayListName("Quiero ir", ir))
        }
        withLang(Lang.PT) {
            assertEquals("Favoritos", displayListName("Favoritos", fav))
            assertEquals("Quero ir", displayListName("Quiero ir", ir))
        }
    }

    @Test
    fun nombresDelUsuarioSeQuedanIgual() = withLang(Lang.EN) {
        assertEquals("Mis sitios", displayListName("Mis sitios", SavedListKind.FAVORITOS.name))
        assertEquals("Favoritos", displayListName("Favoritos", SavedListKind.PROPIA.name))
    }
}
