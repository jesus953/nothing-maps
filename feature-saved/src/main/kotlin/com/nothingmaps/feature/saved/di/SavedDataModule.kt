package com.nothingmaps.feature.saved.di

import android.content.Context
import com.nothingmaps.core.domain.trips.JsonFileTripHistoryRepository
import com.nothingmaps.feature.saved.data.ListsDao
import com.nothingmaps.feature.saved.data.MetaDao
import com.nothingmaps.feature.saved.data.NothingDatabase
import com.nothingmaps.feature.saved.data.PlacesDao
import com.nothingmaps.feature.saved.data.RecentsDao
import com.nothingmaps.feature.saved.data.TripsDao
import com.nothingmaps.feature.saved.data.UserMarkersDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

/**
 * D-42: solo `@Provides` la base y los DAO. Los `@Binds` de los contratos de `:core-model` a las implementaciones
 * Room los hace `:app` (G.3, `SavedBindingsModule`), para no chocar con los `Empty*` de D-07 mientras F8a no está
 * cableada.
 */
@Module
@InstallIn(SingletonComponent::class)
object SavedDataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NothingDatabase = NothingDatabase.build(context)

    /** Mismo fichero de D-41 (`filesDir/trips/history.json`), para que [com.nothingmaps.feature.saved.data.JsonTripsMigrator]
     *  lo lea y lo renombre tras migrar. */
    @Provides
    @Singleton
    fun provideLegacyHistoryFile(@ApplicationContext context: Context): File = File(context.filesDir, "trips/history.json")

    @Provides
    @Singleton
    fun provideLegacyJsonTripHistoryRepository(historyFile: File): JsonFileTripHistoryRepository =
        JsonFileTripHistoryRepository(historyFile)

    @Provides
    fun providePlacesDao(db: NothingDatabase): PlacesDao = db.placesDao()

    @Provides
    fun provideListsDao(db: NothingDatabase): ListsDao = db.listsDao()

    @Provides
    fun provideUserMarkersDao(db: NothingDatabase): UserMarkersDao = db.markersDao()

    @Provides
    fun provideTripsDao(db: NothingDatabase): TripsDao = db.tripsDao()

    @Provides
    fun provideRecentsDao(db: NothingDatabase): RecentsDao = db.recentsDao()

    @Provides
    fun provideMetaDao(db: NothingDatabase): MetaDao = db.metaDao()
}
