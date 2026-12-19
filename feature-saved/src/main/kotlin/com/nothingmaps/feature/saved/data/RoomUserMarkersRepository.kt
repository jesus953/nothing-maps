package com.nothingmaps.feature.saved.data

import com.nothingmaps.core.domain.saved.TextMatch
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.model.UserMarker
import com.nothingmaps.core.model.UserMarkersRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Implementación Room de [UserMarkersRepository] (D-42, D-45). */
@Singleton
class RoomUserMarkersRepository @Inject constructor(
    private val dao: UserMarkersDao,
) : UserMarkersRepository {

    override val isAvailable: Boolean = true

    override fun markers(): Flow<List<UserMarker>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    override fun search(query: String): Flow<List<UserMarker>> = markers().map { list ->
        list.filter { m -> TextMatch.matches(m.name.orEmpty(), query) || TextMatch.matches(m.address.orEmpty(), query) }
    }

    override suspend fun get(id: String): UserMarker? = dao.get(id)?.toDomain()

    override suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker {
        val now = System.currentTimeMillis()
        val marker = UserMarker(
            id = UUID.randomUUID().toString(), position = position, icon = icon,
            name = name?.take(40)?.ifBlank { null }, address = address,
            createdAtMs = now, updatedAtMs = now,
        )
        dao.upsert(marker.toEntity())
        return marker
    }

    override suspend fun update(id: String, icon: MarkerIcon, name: String?) {
        val existing = dao.get(id) ?: return
        dao.upsert(existing.copy(icon = icon.key, name = name?.take(40)?.ifBlank { null }, updatedAtMs = System.currentTimeMillis()))
    }

    override suspend fun delete(id: String): UserMarker? {
        val existing = dao.get(id) ?: return null
        dao.delete(id)
        return existing.toDomain()
    }

    override suspend fun restore(marker: UserMarker) {
        dao.upsert(marker.toEntity())
    }
}

internal fun UserMarkerEntity.toDomain(): UserMarker = UserMarker(
    id = id, position = LatLng(lat, lon), icon = MarkerIcon.fromKey(icon),
    name = name, address = address, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs,
)

internal fun UserMarker.toEntity(): UserMarkerEntity = UserMarkerEntity(
    id = id, lat = position.lat, lon = position.lon, icon = icon.key,
    name = name, address = address, createdAtMs = createdAtMs, updatedAtMs = updatedAtMs,
)
