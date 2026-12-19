package com.nothingmaps.feature.saved.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Tablas de `nothing-maps.db` (D-42, versión 1). Una fila de [PlaceEntity] es la copia de un [com.nothingmaps.core.model.Place]
 * guardado (D-44): se borra sola cuando deja de estar en cualquier lista y no es Casa/Trabajo (ver `PlacesDao.deleteOrphans`).
 */
@Entity(tableName = "places")
data class PlaceEntity(
    @PrimaryKey val placeId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: String,
    val category: String? = null,
    val categoryLabel: String? = null,
    val address: String? = null,
    val locality: String? = null,
    val osmType: String? = null,
    val osmId: Long? = null,
    val special: String? = null,          // NULL | CASA | TRABAJO (unicidad forzada en el DAO, no en el esquema)
    val preferredMode: String? = null,
    val savedAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "lists")
data class ListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,                     // FAVORITOS | QUIERO_IR | PROPIA
    val position: Int,
    val createdAtMs: Long,
)

@Entity(
    tableName = "list_entries",
    primaryKeys = ["listId", "placeId"],
    foreignKeys = [
        ForeignKey(entity = ListEntity::class, parentColumns = ["id"], childColumns = ["listId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PlaceEntity::class, parentColumns = ["placeId"], childColumns = ["placeId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("placeId")],
)
data class ListEntryEntity(
    val listId: Long,
    val placeId: String,
    val addedAtMs: Long,
)

/** [PlaceEntity] con sus membresías, para reconstruir [com.nothingmaps.core.model.SavedPlace] de una vez. */
data class PlaceWithEntries(
    @Embedded val place: PlaceEntity,
    @Relation(parentColumn = "placeId", entityColumn = "placeId") val entries: List<ListEntryEntity>,
)

data class ListCount(val listId: Long, @ColumnInfo(name = "count") val count: Int)

@Entity(tableName = "user_markers")
data class UserMarkerEntity(
    @PrimaryKey val id: String,
    val lat: Double,
    val lon: Double,
    val icon: String,
    val name: String? = null,
    val address: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

/** [elevationJson] serializa el mismo DTO de altimetría que D-41 (JSON), o null si el viaje no la tiene. */
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val arrived: Boolean,
    val destinationName: String? = null,
    val trackPolyline6: String,
    val distanceM: Double,
    val movingTimeS: Double,
    val elapsedS: Double,
    val avgSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val elevationJson: String? = null,
    val savedName: String? = null,
)

@Entity(tableName = "recents")
data class RecentEntity(
    @PrimaryKey val id: String,
    val kind: String,                 // LUGAR | RUTA
    val title: String,
    val whenMs: Long,
    // LUGAR (copia del Place, como en places, para funcionar sin red)
    val placeId: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val placeKind: String? = null,
    val category: String? = null,
    val categoryLabel: String? = null,
    val address: String? = null,
    val locality: String? = null,
    val osmType: String? = null,
    val osmId: Long? = null,
    // RUTA
    val mode: String? = null,
)

@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)
