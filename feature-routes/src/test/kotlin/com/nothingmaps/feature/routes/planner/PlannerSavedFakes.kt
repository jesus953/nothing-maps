package com.nothingmaps.feature.routes.planner

import com.nothingmaps.core.domain.saved.ResolvePlaceNameUseCase
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Guardados en memoria para el planificador (G.9): favoritos por id, como Room con `match` por id. */
internal class FakeSavedPlaces(initial: List<SavedPlace> = emptyList()) : SavedPlacesRepository {
    val all = MutableStateFlow(initial)
    val toggled = mutableListOf<String>()
    override val isAvailable = true
    override fun quickAccess(): Flow<List<QuickAccessPlace>> = flowOf(emptyList())
    override fun home(): Flow<QuickAccessPlace?> = flowOf(null)
    override fun savedIds(): Flow<Set<String>> = all.map { l -> l.map { it.place.id }.toSet() }
    override fun searchLocal(query: String): Flow<List<SearchResult>> = flowOf(emptyList())
    override suspend fun toggleSaved(place: Place): Boolean {
        toggled += place.id
        val existing = all.value.firstOrNull { it.place.id == place.id }
        all.value = if (existing != null) all.value - existing else all.value + SavedPlace(place, setOf(SavedListIds.FAVORITOS), null, null, 0L)
        return existing == null
    }
    override fun lists(): Flow<List<SavedList>> = flowOf(
        listOf(
            SavedList(SavedListIds.FAVORITOS, "Favoritos", SavedListKind.FAVORITOS, 0, 0),
            SavedList(SavedListIds.QUIERO_IR, "Quiero ir", SavedListKind.QUIERO_IR, 0, 1),
        ),
    )
    override fun places(listId: Long): Flow<List<SavedPlace>> = flowOf(emptyList())
    override fun allSaved(): Flow<List<SavedPlace>> = all
    override fun special(): Flow<Map<SpecialPlace, SavedPlace>> =
        all.map { l -> l.filter { it.special != null }.associateBy { it.special!! } }
    override suspend fun get(placeId: String): SavedPlace? = all.value.firstOrNull { it.place.id == placeId }
    override suspend fun match(place: Place): SavedPlace? = get(place.id)
    override suspend fun setMembership(place: Place, listIds: Set<Long>) = Unit
    override suspend fun setSpecial(kind: SpecialPlace, place: Place?) = Unit
    override suspend fun setPreferredMode(placeId: String, mode: TravelMode?) = Unit
    override suspend fun createList(name: String): Long = 3
    override suspend fun renameList(id: Long, name: String) = Unit
    override suspend fun deleteList(id: Long) = Unit
    override suspend fun remove(placeId: String) = Unit
}

internal class FakeUserMarkers(initial: List<UserMarker> = emptyList()) : UserMarkersRepository {
    val all = MutableStateFlow(initial)
    override val isAvailable = true
    override fun markers(): Flow<List<UserMarker>> = all
    override fun search(query: String): Flow<List<UserMarker>> = flowOf(emptyList())
    override suspend fun get(id: String): UserMarker? = all.value.firstOrNull { it.id == id }
    override suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker = error("no se usa")
    override suspend fun update(id: String, icon: MarkerIcon, name: String?) = Unit
    override suspend fun delete(id: String): UserMarker? = null
    override suspend fun restore(marker: UserMarker) = Unit
}

/** Photon reverse de pega: devuelve [place] (o nada) para cualquier punto. */
internal class FakeReverseGeocoder(private val place: Place? = null) : GeocoderRepository {
    override suspend fun search(query: String, near: LatLng?, limit: Int) = Result.success(emptyList<SearchResult>())
    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int) = Result.success(emptyList<SearchResult>())
    override suspend fun reverse(point: LatLng): Result<Place?> = Result.success(place)
}

internal fun resolvePlaceName(place: Place? = null) = ResolvePlaceNameUseCase(FakeReverseGeocoder(place))
