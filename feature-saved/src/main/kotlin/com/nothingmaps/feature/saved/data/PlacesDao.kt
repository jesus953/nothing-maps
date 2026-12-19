package com.nothingmaps.feature.saved.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlacesDao {
    @Transaction
    @Query("SELECT * FROM places")
    fun observeAllWithEntries(): Flow<List<PlaceWithEntries>>

    @Transaction
    @Query("SELECT * FROM places WHERE placeId = :placeId")
    suspend fun getWithEntries(placeId: String): PlaceWithEntries?

    @Query("SELECT * FROM places WHERE placeId = :placeId")
    suspend fun getPlace(placeId: String): PlaceEntity?

    @Transaction
    @Query("SELECT * FROM places")
    suspend fun getAllWithEntriesOnce(): List<PlaceWithEntries>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: PlaceEntity)

    @Query("DELETE FROM places WHERE placeId = :placeId")
    suspend fun deletePlace(placeId: String)

    @Query("DELETE FROM list_entries WHERE placeId = :placeId")
    suspend fun deleteEntriesForPlace(placeId: String)

    @Query("DELETE FROM list_entries WHERE placeId = :placeId AND listId NOT IN (:keepListIds)")
    suspend fun deleteEntriesNotIn(placeId: String, keepListIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEntries(entries: List<ListEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureEntry(entry: ListEntryEntity)

    @Query("UPDATE places SET special = NULL WHERE special = :kind")
    suspend fun clearSpecial(kind: String)

    @Query("UPDATE places SET name = :name, updatedAtMs = :nowMs WHERE placeId = :placeId")
    suspend fun rename(placeId: String, name: String, nowMs: Long)

    @Query("UPDATE places SET preferredMode = :mode WHERE placeId = :placeId")
    suspend fun updatePreferredMode(placeId: String, mode: String?)

    /** D-44: un lugar sin listas y sin marca especial no tiene razón para seguir en la base. */
    @Query("DELETE FROM places WHERE special IS NULL AND placeId NOT IN (SELECT placeId FROM list_entries)")
    suspend fun deleteOrphans()
}

@Dao
interface ListsDao {
    @Query("SELECT * FROM lists ORDER BY position")
    fun observeLists(): Flow<List<ListEntity>>

    @Query("SELECT listId, COUNT(*) as count FROM list_entries GROUP BY listId")
    fun observeCounts(): Flow<List<ListCount>>

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun get(id: Long): ListEntity?

    @Query("SELECT MAX(position) FROM lists")
    suspend fun maxPosition(): Int?

    @Insert
    suspend fun insert(list: ListEntity): Long

    @Query("UPDATE lists SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM lists WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface UserMarkersDao {
    @Query("SELECT * FROM user_markers ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<UserMarkerEntity>>

    @Query("SELECT * FROM user_markers WHERE id = :id")
    suspend fun get(id: String): UserMarkerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(marker: UserMarkerEntity)

    @Query("DELETE FROM user_markers WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TripsDao {
    @Query("SELECT * FROM trips ORDER BY endedAtMs DESC")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips ORDER BY endedAtMs DESC")
    suspend fun getAllOnce(): List<TripEntity>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun get(id: String): TripEntity?

    @Query("SELECT id FROM trips")
    suspend fun allIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(trip: TripEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoring(trips: List<TripEntity>)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface RecentsDao {
    @Query("SELECT * FROM recents ORDER BY whenMs DESC")
    fun observeAll(): Flow<List<RecentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: RecentEntity)

    @Query("DELETE FROM recents WHERE id = :id")
    suspend fun delete(id: String)

    /** Máx. 30 recientes (D-42): poda los más antiguos al insertar. */
    @Query("DELETE FROM recents WHERE id NOT IN (SELECT id FROM recents ORDER BY whenMs DESC LIMIT :keep)")
    suspend fun trimTo(keep: Int)
}

@Dao
interface MetaDao {
    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun set(entity: MetaEntity)
}
