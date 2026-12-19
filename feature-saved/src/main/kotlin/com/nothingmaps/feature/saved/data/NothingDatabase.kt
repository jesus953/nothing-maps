package com.nothingmaps.feature.saved.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nothingmaps.core.model.SavedListIds

/**
 * Base única de F8a (D-42): favoritos, listas, marcadores propios, historial de viajes y recientes. Versión de
 * esquema 1, exportada en `feature-saved/schemas/`. Nunca `fallbackToDestructiveMigration` (hay datos reales del
 * cliente); una discrepancia de esquema debe fallar de forma ruidosa, no borrar la base.
 */
@Database(
    entities = [
        PlaceEntity::class, ListEntity::class, ListEntryEntity::class,
        UserMarkerEntity::class, TripEntity::class, RecentEntity::class, MetaEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class NothingDatabase : RoomDatabase() {
    abstract fun placesDao(): PlacesDao
    abstract fun listsDao(): ListsDao
    abstract fun markersDao(): UserMarkersDao
    abstract fun tripsDao(): TripsDao
    abstract fun recentsDao(): RecentsDao
    abstract fun metaDao(): MetaDao

    companion object {
        const val NAME = "nothing-maps.db"

        fun build(context: Context): NothingDatabase =
            Room.databaseBuilder(context, NothingDatabase::class.java, NAME)
                .addCallback(SeedListsCallback)
                .build()

        fun buildInMemory(context: Context): NothingDatabase =
            Room.inMemoryDatabaseBuilder(context, NothingDatabase::class.java)
                .addCallback(SeedListsCallback)
                .build()
    }
}

/** Siembra FAVORITOS (id fijo [SavedListIds.FAVORITOS]) y QUIERO_IR ([SavedListIds.QUIERO_IR]) al crear la base:
 *  se crean solas y no se borran (D-44). Ids fijos para que accesos rápidos (G.14) y el coche (G.15) no dependan
 *  de consultar `lists()` primero. */
private object SeedListsCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        val now = System.currentTimeMillis()
        db.execSQL(
            "INSERT INTO lists (id, name, kind, position, createdAtMs) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>(SavedListIds.FAVORITOS, "Favoritos", "FAVORITOS", 0, now),
        )
        db.execSQL(
            "INSERT INTO lists (id, name, kind, position, createdAtMs) VALUES (?, ?, ?, ?, ?)",
            arrayOf<Any>(SavedListIds.QUIERO_IR, "Quiero ir", "QUIERO_IR", 1, now),
        )
    }
}
