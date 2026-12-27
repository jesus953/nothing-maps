package com.nothingmaps.feature.saved.data

import com.nothingmaps.core.i18n.tr
import androidx.room.withTransaction
import com.nothingmaps.core.domain.saved.TextMatch
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmRef
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.QuickAccessPlace
import com.nothingmaps.core.model.SavedList
import com.nothingmaps.core.model.SavedListIds
import com.nothingmaps.core.model.SavedListKind
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SearchResult
import com.nothingmaps.core.model.SearchSource
import com.nothingmaps.core.model.SpecialPlace
import com.nothingmaps.core.model.TravelMode
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Implementación Room de [SavedPlacesRepository] (D-42, D-44). */
@Singleton
class RoomSavedPlacesRepository @Inject constructor(
    private val db: NothingDatabase,
    private val placesDao: PlacesDao,
    private val listsDao: ListsDao,
) : SavedPlacesRepository {

    private fun now() = System.currentTimeMillis()

    override val isAvailable: Boolean = true

    private fun observeSaved(): Flow<List<SavedPlace>> =
        placesDao.observeAllWithEntries().map { rows -> rows.map { it.toDomain() } }

    override fun allSaved(): Flow<List<SavedPlace>> = observeSaved()

    override fun lists(): Flow<List<SavedList>> =
        combine(listsDao.observeLists(), listsDao.observeCounts()) { lists, counts ->
            val countByList = counts.associate { it.listId to it.count }
            lists.sortedBy { it.position }.map { l ->
                SavedList(l.id, displayListName(l.name, l.kind), SavedListKind.valueOf(l.kind), countByList[l.id] ?: 0, l.position)
            }
        }

    override fun places(listId: Long): Flow<List<SavedPlace>> =
        observeSaved().map { all -> all.filter { listId in it.listIds }.sortedByDescending { it.savedAtMs } }

    override fun special(): Flow<Map<SpecialPlace, SavedPlace>> =
        observeSaved().map { all -> all.mapNotNull { sp -> sp.special?.let { it to sp } }.toMap() }

    override fun savedIds(): Flow<Set<String>> = observeSaved().map { all -> all.map { it.place.id }.toSet() }

    override fun home(): Flow<QuickAccessPlace?> = special().map { it[SpecialPlace.CASA]?.toQuickAccess(homeLabel(), isHome = true) }

    override fun quickAccess(): Flow<List<QuickAccessPlace>> =
        combine(special(), places(SavedListIds.FAVORITOS)) { specials, favorites ->
            val result = mutableListOf<QuickAccessPlace>()
            specials[SpecialPlace.CASA]?.let { result += it.toQuickAccess(homeLabel(), isHome = true) }
            specials[SpecialPlace.TRABAJO]?.let { result += it.toQuickAccess(workLabel(), isHome = false) }
            val already = result.map { it.place.id }.toSet()
            favorites.filterNot { it.place.id in already }
                .sortedByDescending { it.savedAtMs }
                .forEach { result += it.toQuickAccess(it.place.name, isHome = false) }
            result.take(8)
        }

    override fun searchLocal(query: String): Flow<List<SearchResult>> = observeSaved().map { all ->
        all.filter { sp -> TextMatch.matches(sp.place.name, query) || sp.place.address?.let { TextMatch.matches(it, query) } == true }
            .map { SearchResult(it.place, distanceM = null, source = SearchSource.GUARDADO) }
    }

    override suspend fun toggleSaved(place: Place): Boolean {
        val existing = match(place)
        return if (existing != null && SavedListIds.FAVORITOS in existing.listIds) {
            setMembership(existing.place, existing.listIds - SavedListIds.FAVORITOS)
            false
        } else {
            setMembership(existing?.place ?: place, (existing?.listIds ?: emptySet()) + SavedListIds.FAVORITOS)
            true
        }
    }

    override suspend fun get(placeId: String): SavedPlace? = placesDao.getWithEntries(placeId)?.toDomain()

    override suspend fun match(place: Place): SavedPlace? {
        get(place.id)?.let { return it }
        val target = TextMatch.normalize(place.name)
        return placesDao.getAllWithEntriesOnce().asSequence()
            .map { it.toDomain() }
            .firstOrNull { candidate ->
                TextMatch.normalize(candidate.place.name) == target &&
                    haversineM(candidate.place.position, place.position) < 15.0
            }
    }

    override suspend fun setMembership(place: Place, listIds: Set<Long>) = db.withTransaction {
        val now = now()
        val existing = placesDao.getPlace(place.id)
        if (listIds.isEmpty() && existing?.special == null) {
            placesDao.deletePlace(place.id)
            return@withTransaction
        }
        placesDao.upsert(
            place.toEntity(now).copy(
                name = existing?.name ?: place.name,     // el nombre que le haya puesto el usuario manda
                special = existing?.special,
                preferredMode = existing?.preferredMode,
                savedAtMs = existing?.savedAtMs ?: now,
            ),
        )
        if (listIds.isEmpty()) {
            placesDao.deleteEntriesForPlace(place.id)
        } else {
            placesDao.deleteEntriesNotIn(place.id, listIds.toList())
            placesDao.insertEntries(listIds.map { ListEntryEntity(it, place.id, now) })
        }
    }

    override suspend fun setSpecial(kind: SpecialPlace, place: Place?) = db.withTransaction {
        placesDao.clearSpecial(kind.name)
        if (place != null) {
            val now = now()
            val existing = placesDao.getPlace(place.id)
            placesDao.upsert(
                place.toEntity(now).copy(
                    name = existing?.name ?: place.name,
                    special = kind.name,
                    preferredMode = existing?.preferredMode,
                    savedAtMs = existing?.savedAtMs ?: now,
                ),
            )
            placesDao.ensureEntry(ListEntryEntity(SavedListIds.FAVORITOS, place.id, now))
        }
        // El que perdió la marca (o el que la tenía y ya no tiene listas) puede haber quedado huérfano (D-44).
        placesDao.deleteOrphans()
    }

    override suspend fun setPreferredMode(placeId: String, mode: TravelMode?) =
        placesDao.updatePreferredMode(placeId, mode?.name)

    override suspend fun createList(name: String): Long {
        val position = (listsDao.maxPosition() ?: -1) + 1
        return listsDao.insert(ListEntity(name = name, kind = SavedListKind.PROPIA.name, position = position, createdAtMs = now()))
    }

    override suspend fun renameList(id: Long, name: String) = listsDao.rename(id, name)

    override suspend fun renamePlace(placeId: String, name: String) = placesDao.rename(placeId, name, now())

    override suspend fun deleteList(id: Long) {
        require(id != SavedListIds.FAVORITOS && id != SavedListIds.QUIERO_IR) { "No se puede borrar la lista $id (Favoritos/Quiero ir)" }
        db.withTransaction {
            listsDao.delete(id)
            placesDao.deleteOrphans()
        }
    }

    override suspend fun remove(placeId: String) = db.withTransaction {
        placesDao.deleteEntriesForPlace(placeId)
        placesDao.deleteOrphans()
    }

    private fun SavedPlace.toQuickAccess(label: String, isHome: Boolean) = QuickAccessPlace(
        place = place, label = label, isHome = isHome,
        isFavorite = SavedListIds.FAVORITOS in listIds, preferredMode = preferredMode,
    )
}

private fun homeLabel() = tr("Casa", "Home", "Casa")
private fun workLabel() = tr("Trabajo", "Work", "Trabalho")

/**
 * Las dos listas sembradas se guardan con su nombre en español («Favoritos», «Quiero ir», ver `SeedListsCallback`):
 * mientras el usuario no les cambie el nombre, se muestran en el idioma de la interfaz. Lo guardado no se toca.
 */
internal fun displayListName(storedName: String, kind: String): String = when {
    kind == SavedListKind.FAVORITOS.name && storedName == "Favoritos" -> tr("Favoritos", "Favorites", "Favoritos")
    kind == SavedListKind.QUIERO_IR.name && storedName == "Quiero ir" -> tr("Quiero ir", "Want to go", "Quero ir")
    else -> storedName
}

internal fun PlaceWithEntries.toDomain(): SavedPlace = SavedPlace(
    place = place.toPlace(),
    listIds = entries.map { it.listId }.toSet(),
    special = place.special?.let { SpecialPlace.valueOf(it) },
    preferredMode = place.preferredMode?.let { TravelMode.valueOf(it) },
    savedAtMs = place.savedAtMs,
)

internal fun PlaceEntity.toPlace(): Place = Place(
    id = placeId,
    name = name,
    position = LatLng(lat, lon),
    kind = PlaceKind.valueOf(kind),
    category = category?.let { PoiCategory.valueOf(it) },
    categoryLabel = categoryLabel,
    address = address,
    locality = locality,
    osm = osmType?.let { t -> osmId?.let { id -> OsmRef(OsmType.valueOf(t), id) } },
)

internal fun Place.toEntity(savedAtMs: Long): PlaceEntity = PlaceEntity(
    placeId = id,
    name = name,
    lat = position.lat,
    lon = position.lon,
    kind = kind.name,
    category = category?.name,
    categoryLabel = categoryLabel,
    address = address,
    locality = locality,
    osmType = osm?.type?.name,
    osmId = osm?.id,
    special = null,
    preferredMode = null,
    savedAtMs = savedAtMs,
    updatedAtMs = savedAtMs,
)

/** Distancia entre dos puntos en metros (fórmula haversine); mismo cálculo que en el resto de `:core-model` (p.ej.
 *  `RouteGeometry`), copiado aquí porque `:feature-saved` no depende del paquete `domain` de navegación. */
internal fun haversineM(a: LatLng, b: LatLng): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}
