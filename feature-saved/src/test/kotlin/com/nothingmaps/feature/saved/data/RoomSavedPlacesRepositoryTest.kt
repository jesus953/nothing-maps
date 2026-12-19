package com.nothingmaps.feature.saved.data

import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SpecialPlace
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** DAO y `SavedPlacesRepository` de Room en memoria (D-42, D-44): siembra, CASA único, setSpecial, match y huérfanos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomSavedPlacesRepositoryTest {

    private lateinit var db: NothingDatabase
    private lateinit var repo: RoomSavedPlacesRepository

    @BeforeTest
    fun setUp() {
        db = NothingDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        repo = RoomSavedPlacesRepository(db, db.placesDao(), db.listsDao())
    }

    @AfterTest
    fun tearDown() {
        db.close()
    }

    private fun place(id: String, name: String, lat: Double = 37.1524, lon: Double = -1.8945) =
        Place(id = id, name = name, position = LatLng(lat, lon), kind = PlaceKind.POI)

    @Test
    fun siembra_favoritos_y_quiero_ir_y_no_se_pueden_borrar() = runTest {
        val lists = repo.lists().first()

        assertEquals(2, lists.size)
        assertEquals(SavedListKind.FAVORITOS, lists[0].kind)
        assertEquals(SavedListIds.FAVORITOS, lists[0].id)
        assertEquals(SavedListKind.QUIERO_IR, lists[1].kind)
        assertEquals(SavedListIds.QUIERO_IR, lists[1].id)

        assertFailsWith<IllegalArgumentException> { repo.deleteList(SavedListIds.FAVORITOS) }
        assertFailsWith<IllegalArgumentException> { repo.deleteList(SavedListIds.QUIERO_IR) }
    }

    @Test
    fun setMembership_guarda_y_toggleSaved_alterna_favoritos() = runTest {
        val p = place("osm:N1", "Café Plaza")

        assertTrue(repo.toggleSaved(p))
        assertEquals(setOf("osm:N1"), repo.savedIds().first())
        assertEquals(setOf(SavedListIds.FAVORITOS), repo.get("osm:N1")?.listIds)

        assertEquals(false, repo.toggleSaved(p))
        assertEquals(emptySet(), repo.savedIds().first())
        assertNull(repo.get("osm:N1"))   // huérfano: sin listas ni special, se borra
    }

    @Test
    fun lugar_huerfano_se_borra_al_vaciar_membresia() = runTest {
        val p = place("osm:N2", "Playa del Faro")
        repo.setMembership(p, setOf(SavedListIds.FAVORITOS))
        assertEquals(1, repo.allSaved().first().size)

        repo.setMembership(p, emptySet())

        assertEquals(0, repo.allSaved().first().size)
        assertNull(repo.get("osm:N2"))
    }

    @Test
    fun setSpecial_casa_es_unico_y_entra_en_favoritos() = runTest {
        val casaVieja = place("osm:N10", "Calle Falsa 123")
        val casaNueva = place("osm:N11", "Calle Verdadera 1")

        repo.setSpecial(SpecialPlace.CASA, casaVieja)
        assertEquals("osm:N10", repo.special().first()[SpecialPlace.CASA]?.place?.id)
        assertTrue(repo.get("osm:N10")!!.listIds.contains(SavedListIds.FAVORITOS))

        repo.setSpecial(SpecialPlace.CASA, casaNueva)

        val specials = repo.special().first()
        assertEquals("osm:N11", specials[SpecialPlace.CASA]?.place?.id)
        assertEquals(1, specials.count { it.value.special == SpecialPlace.CASA })
        // la anterior deja de ser Casa pero sigue en Favoritos (no se le tocó la membresía)
        assertNull(repo.get("osm:N10")?.special)
        assertTrue(repo.get("osm:N10")!!.listIds.contains(SavedListIds.FAVORITOS))
    }

    @Test
    fun setSpecial_null_quita_la_marca_y_borra_si_queda_huerfano() = runTest {
        val trabajo = place("osm:N20", "Polígono Industrial")
        repo.setSpecial(SpecialPlace.TRABAJO, trabajo)
        repo.setMembership(trabajo, emptySet())   // se quita también de Favoritos, pero sigue por ser TRABAJO
        assertEquals("osm:N20", repo.get("osm:N20")?.place?.id)

        repo.setSpecial(SpecialPlace.TRABAJO, null)

        assertNull(repo.get("osm:N20"))
    }

    @Test
    fun match_por_id_exacto() = runTest {
        val p = place("osm:N30", "Ayuntamiento")
        repo.setMembership(p, setOf(SavedListIds.QUIERO_IR))

        val found = repo.match(place("osm:N30", "Otro nombre cualquiera", lat = 0.0, lon = 0.0))

        assertEquals("osm:N30", found?.place?.id)
    }

    @Test
    fun match_por_15_metros_y_mismo_nombre_normalizado() = runTest {
        val poi = place("geo:37.15240,-1.89450", "Fuente Morisca", lat = 37.15240, lon = -1.89450)
        repo.setMembership(poi, setOf(SavedListIds.FAVORITOS))

        // Mismo sitio visto por Photon con otro id, a menos de 15 m y "FUENTE morisca" (sin tilde/mayúsculas).
        val cercano = place("osm:W99", "FUENTE morisca", lat = 37.152430, lon = -1.894470)
        val lejano = place("osm:W100", "Fuente Morisca", lat = 37.16000, lon = -1.89450)

        assertEquals(poi.id, repo.match(cercano)?.place?.id)
        assertNull(repo.match(lejano))
    }

    @Test
    fun deleteList_borra_lista_propia_y_deja_huerfanos_fuera() = runTest {
        val id = repo.createList("Playas")
        val p = place("osm:N40", "Playa del Faro")
        repo.setMembership(p, setOf(id))

        repo.deleteList(id)

        assertEquals(2, repo.lists().first().size)   // Favoritos y Quiero ir siguen; Playas ha desaparecido
        assertNull(repo.get("osm:N40"))
    }

    @Test
    fun renamePlace_cambia_el_nombre_y_volver_a_guardar_lo_conserva() = runTest {
        val p = place("geo:37.15240,-1.89450", "Calle de la Fortaleza")
        repo.setSpecial(SpecialPlace.CASA, p)

        repo.renamePlace(p.id, "Casa de mis padres")
        assertEquals("Casa de mis padres", repo.special().first()[SpecialPlace.CASA]?.place?.name)

        // La ficha vuelve a guardarlo con el nombre original (otra lista, o Casa otra vez): manda el del usuario.
        repo.setMembership(p, setOf(SavedListIds.FAVORITOS, SavedListIds.QUIERO_IR))
        repo.setSpecial(SpecialPlace.CASA, p)
        assertEquals("Casa de mis padres", repo.get(p.id)?.place?.name)
        assertEquals("Casa de mis padres", repo.match(p)?.place?.name)   // mismo id: sigue encontrándolo
    }
}
