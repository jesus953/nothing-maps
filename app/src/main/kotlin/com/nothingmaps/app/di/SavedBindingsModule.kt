package com.nothingmaps.app.di

import com.nothingmaps.core.model.RecentsRepository
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.UserMarkersRepository
import com.nothingmaps.feature.saved.data.RoomRecentsRepository
import com.nothingmaps.feature.saved.data.RoomSavedPlacesRepository
import com.nothingmaps.feature.saved.data.RoomUserMarkersRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** G.3 (D-42): cablea los contratos de guardados, marcadores e historial (recientes) a las implementaciones Room
 *  de `:feature-saved`, sustituyendo a los `Empty*` de D-07 en [PreferencesModule]. */
@Module
@InstallIn(SingletonComponent::class)
abstract class SavedBindingsModule {
    @Binds
    @Singleton
    abstract fun bindSavedPlacesRepository(impl: RoomSavedPlacesRepository): SavedPlacesRepository

    @Binds
    @Singleton
    abstract fun bindUserMarkersRepository(impl: RoomUserMarkersRepository): UserMarkersRepository

    @Binds
    @Singleton
    abstract fun bindRecentsRepository(impl: RoomRecentsRepository): RecentsRepository
}
