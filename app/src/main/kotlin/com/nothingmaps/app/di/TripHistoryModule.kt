package com.nothingmaps.app.di

import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.feature.saved.data.RoomTripHistoryRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** D-41 → D-42/D-43 (G.3): el historial de viajes ahora vive en Room (`:feature-saved`), con migración perezosa
 *  del JSON de `filesDir/trips/history.json` la primera vez que se usa. */
@Module
@InstallIn(SingletonComponent::class)
abstract class TripHistoryModule {
    @Binds
    @Singleton
    abstract fun bindTripHistoryRepository(impl: RoomTripHistoryRepository): TripHistoryRepository
}
