package com.nothingmaps.core.map.location.di

import android.content.Context
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.nothingmaps.core.map.location.SimulatedLocationProvider
import com.nothingmaps.core.map.location.SwitchingLocationProvider
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.LocationSimulation
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Ubicación (T2.5, T9.3/D-13): [SwitchingLocationProvider] (Fused o simulado) y la simulación real en TODAS las
 * versiones. Decisión del cliente (8-oct): la versión normal también simula el viaje (pulsación larga en la tarjeta
 * de maniobra; desvío en la hora de llegada). Lo que solo existe en depuración son las órdenes por adb del coche.
 */
@Module
@InstallIn(SingletonComponent::class)
object LocationModule {
    @Provides
    @Singleton
    fun provideFusedLocationProviderClient(@ApplicationContext context: Context): FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)

    @Provides
    @Singleton
    fun provideLocationProvider(switching: SwitchingLocationProvider): LocationProvider = switching

    @Provides
    @Singleton
    fun provideLocationSimulation(simulated: SimulatedLocationProvider): LocationSimulation = simulated
}
