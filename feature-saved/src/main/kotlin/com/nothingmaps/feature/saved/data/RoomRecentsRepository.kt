package com.nothingmaps.feature.saved.data

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.OsmRef
import com.nothingmaps.core.model.OsmType
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.RecentItem
import com.nothingmaps.core.model.RecentsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val MAX_RECENTS = 30

/** Implementación Room de [RecentsRepository] (D-42): máx. [MAX_RECENTS], poda al insertar. */
@Singleton
class RoomRecentsRepository @Inject constructor(
    private val dao: RecentsDao,
) : RecentsRepository {

    override fun recents(): Flow<List<RecentItem>> = dao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override suspend fun addPlace(place: Place) {
        dao.upsert(place.toRecentEntity(System.currentTimeMillis()))
        dao.trimTo(MAX_RECENTS)
    }

    override suspend fun remove(id: String) = dao.delete(id)
}

private fun RecentEntity.toDomain(): RecentItem? = when (kind) {
    "LUGAR" -> {
        val pid = placeId ?: return null
        RecentItem.Lugar(
            id = id,
            place = Place(
                id = pid, name = title, position = LatLng(lat ?: 0.0, lon ?: 0.0),
                kind = placeKind?.let { PlaceKind.valueOf(it) } ?: PlaceKind.POI,
                category = category?.let { PoiCategory.valueOf(it) }, categoryLabel = categoryLabel,
                address = address, locality = locality,
                osm = osmType?.let { t -> osmId?.let { oid -> OsmRef(OsmType.valueOf(t), oid) } },
            ),
            whenMs = whenMs,
        )
    }
    "RUTA" -> mode?.let { RecentItem.Ruta(id = id, title = title, mode = com.nothingmaps.core.model.TravelMode.valueOf(it), whenMs = whenMs) }
    else -> null
}

private fun Place.toRecentEntity(whenMs: Long): RecentEntity = RecentEntity(
    id = "lugar:$id",
    kind = "LUGAR",
    title = name,
    whenMs = whenMs,
    placeId = id,
    lat = position.lat,
    lon = position.lon,
    placeKind = kind.name,
    category = category?.name,
    categoryLabel = categoryLabel,
    address = address,
    locality = locality,
    osmType = osm?.type?.name,
    osmId = osm?.id,
)
