package com.nothingmaps.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nothingmaps.app.data.DataStoreAppPreferences
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TrafficIncident
import com.nothingmaps.core.model.TrafficIncidentsProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class EmptyTrafficIncidentsProvider @Inject constructor() : TrafficIncidentsProvider {
    override fun incidents(route: Route): Flow<List<TrafficIncident>> = flowOf(emptyList())
}

/** T8.4: sustituye al `DefaultAppPreferences` en memoria de D-07 (perdía `openPlaceSheet` y las fuentes elegidas al
 *  cerrar la app) por [DataStoreAppPreferences] sobre DataStore Preferences, persistente en
 *  `filesDir/datastore/app_preferences.preferences_pb`. Un único binding para toda la interfaz [AppPreferences]. */
@Module
@InstallIn(SingletonComponent::class)
object AppPreferencesDataStoreModule {
    @Provides
    @Singleton
    fun provideAppPreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) { context.preferencesDataStoreFile("app_preferences") }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PreferencesModule {
    @Binds
    @Singleton
    abstract fun bindAppPreferences(impl: DataStoreAppPreferences): AppPreferences

    @Binds
    @Singleton
    abstract fun bindTrafficIncidentsProvider(impl: EmptyTrafficIncidentsProvider): TrafficIncidentsProvider
}
