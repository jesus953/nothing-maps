package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

private class FakeSavedPlacesRepository : SavedPlacesRepository {
    override val isAvailable = true
    private val places = LinkedHashMap<String, SavedPlace>()
    private val listsFlow = MutableStateFlow(
        listOf(
            SavedList(SavedListIds.FAVORITOS, "Favoritos", SavedListKind.FAVORITOS, 0, 0),
            SavedList(SavedListIds.QUIERO_IR, "Quiero ir", SavedListKind.QUIERO_IR, 0, 1),
        ),
    )

    override fun quickAccess(): Flow<List<QuickAccessPlace>> = throw NotImplementedError()
    override fun home(): Flow<QuickAccessPlace?> = throw NotImplementedError()
    override fun savedIds(): Flow<Set<String>> = throw NotImplementedError()
    override fun searchLocal(query: String): Flow<List<SearchResult>> = throw NotImplementedError()

    override suspend fun toggleSaved(place: Place): Boolean {
        val existing = places[place.id]
        return if (existing != null && SavedListIds.FAVORITOS in existing.listIds) {
            setMembership(place, existing.listIds - SavedListIds.FAVORITOS)
            false
        } else {
            setMembership(place, (existing?.listIds ?: emptySet()) + SavedListIds.FAVORITOS)
            true
        }
    }

    override fun lists(): Flow<List<SavedList>> = listsFlow
    override fun places(listId: Long): Flow<List<SavedPlace>> = throw NotImplementedError()
    override fun allSaved(): Flow<List<SavedPlace>> = throw NotImplementedError()
    override fun special(): Flow<Map<SpecialPlace, SavedPlace>> = MutableStateFlow(
        places.values.mapNotNull { sp -> sp.special?.let { it to sp } }.toMap(),
    )

    override suspend fun get(placeId: String): SavedPlace? = places[placeId]
    override suspend fun match(place: Place): SavedPlace? = places[place.id]

    override suspend fun setMembership(place: Place, listIds: Set<Long>) {
        if (listIds.isEmpty() && places[place.id]?.special == null) {
            places.remove(place.id)
            return
        }
        val existing = places[place.id]
        places[place.id] = SavedPlace(place, listIds, existing?.special, existing?.preferredMode, existing?.savedAtMs ?: 0L)
    }

    override suspend fun setSpecial(kind: SpecialPlace, place: Place?) {
        places.replaceAll { _, sp -> if (sp.special == kind) sp.copy(special = null) else sp }
        if (place != null) {
            val existing = places[place.id]
            places[place.id] = SavedPlace(place, (existing?.listIds ?: emptySet()) + SavedListIds.FAVORITOS, kind, existing?.preferredMode, existing?.savedAtMs ?: 0L)
        }
    }

    override suspend fun setPreferredMode(placeId: String, mode: TravelMode?) {}

    override suspend fun createList(name: String): Long {
        val id = (listsFlow.value.maxOf { it.id }) + 1
        listsFlow.value = listsFlow.value + SavedList(id, name, SavedListKind.PROPIA, 0, listsFlow.value.size)
        return id
    }

    override suspend fun renameList(id: Long, name: String) {}
    override suspend fun deleteList(id: Long) {}
    override suspend fun remove(placeId: String) {
        places.remove(placeId)
    }
}

class SaveToListControllerTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var scope: TestScope
    private lateinit var repo: FakeSavedPlacesRepository
    private lateinit var controller: SaveToListController

    private val place = Place(id = "osm:N1", name = "Café Plaza", position = LatLng(37.0, -1.0), kind = PlaceKind.POI)

    @BeforeTest
    fun setUp() {
        scope = TestScope(dispatcher)
        repo = FakeSavedPlacesRepository()
        controller = SaveToListController(repo, scope)
    }

    @Test
    fun quickToggle_guarda_en_favoritos_y_avisa() = scope.runTest {
        controller.quickToggle(place)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(setOf(SavedListIds.FAVORITOS), repo.get(place.id)?.listIds)
    }

    @Test
    fun open_rellena_el_estado_con_las_listas_y_lo_ya_marcado() = scope.runTest {
        repo.setMembership(place, setOf(SavedListIds.QUIERO_IR))

        controller.open(place)
        dispatcher.scheduler.advanceUntilIdle()

        val state = controller.state.value
        assertEquals(place, state?.place)
        assertEquals(setOf(SavedListIds.QUIERO_IR), state?.checked)
        assertEquals(2, state?.lists?.size)
    }

    @Test
    fun toggleList_y_confirm_guardan_la_membresia_elegida() = scope.runTest {
        controller.open(place)
        dispatcher.scheduler.advanceUntilIdle()

        controller.toggleList(SavedListIds.FAVORITOS)
        controller.confirm()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(setOf(SavedListIds.FAVORITOS), repo.get(place.id)?.listIds)
        assertNull(controller.state.value)
    }

    @Test
    fun toggleSpecial_casa_y_confirm_marca_casa() = scope.runTest {
        controller.open(place)
        dispatcher.scheduler.advanceUntilIdle()

        controller.toggleSpecial(SpecialPlace.CASA)
        controller.confirm()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(SpecialPlace.CASA, repo.get(place.id)?.special)
        assertTrue(repo.get(place.id)!!.listIds.contains(SavedListIds.FAVORITOS))
    }

    @Test
    fun newList_la_anade_y_la_marca() = scope.runTest {
        controller.open(place)
        dispatcher.scheduler.advanceUntilIdle()

        controller.newList("Playas")
        dispatcher.scheduler.advanceUntilIdle()

        val state = controller.state.value!!
        val newList = state.lists.last()
        assertEquals("Playas", newList.name)
        assertTrue(newList.id in state.checked)
    }

    @Test
    fun dismiss_cierra_sin_guardar() = scope.runTest {
        controller.open(place)
        dispatcher.scheduler.advanceUntilIdle()

        controller.dismiss()

        assertNull(controller.state.value)
        assertNull(repo.get(place.id))
    }
}
