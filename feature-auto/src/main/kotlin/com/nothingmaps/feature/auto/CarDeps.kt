package com.nothingmaps.feature.auto

import com.nothingmaps.core.domain.routes.InMemoryPlaceCache
import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.model.LocationSimulation
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.PlaceCache
import com.nothingmaps.core.model.RadarFeed
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.CarConnectionState
import com.nothingmaps.core.model.RouteSelectionStore
import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.core.model.VoiceMute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/**
 * Dependencias que Hilt inyecta en [NothingCarAppService] y se pasan a mano a `Session`/pantallas
 * (D-30: no son componentes Android). Salen del mismo grafo que `:app` (plan-auto.md §2.3).
 * T9.6 añade [simulation] (AUTO_DRIVE del DHU, solo depuración: en release es `NoopLocationSimulation`) y [radar]
 * (aviso de radar de alcance de aplicación, el mismo que ve el móvil; A1).
 */
class CarDeps @Inject constructor(
    val geocoder: GeocoderRepository,
    val routing: RoutingRepository,
    val prefs: AppPreferences,
    val location: LocationProvider,
    val engine: NavigationEngine,
    val session: NavigationSessionController,
    val routeSelection: RouteSelectionStore,
    val placeCache: PlaceCache,
    val simulation: LocationSimulation,
    val radar: RadarFeed,
    /** Silencio de Hera del viaje, el mismo que el `altavoz` del móvil. */
    val voice: VoiceMute,
    /** Marca de sesión de coche abierta (para «Voz en el coche»). */
    val carConnection: CarConnectionState,
    /** Resumen del viaje (distancia, tiempos, velocidades) para la llegada. */
    val trip: com.nothingmaps.core.domain.navigation.TripSummarySource,
    /** Casa, Trabajo y Favoritos del móvil para Buscar del coche. */
    val savedPlaces: com.nothingmaps.core.model.SavedPlacesRepository,
    val recents: com.nothingmaps.core.model.RecentsRepository,
)

/**
 * Unico binding que faltaba en el grafo de `:app` para completar [CarDeps]: el resto de tipos ya
 * los ligan `:feature-search`, `:feature-routes`/`:feature-navigation` y `:app` (di/PreferencesModule).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class CarPlaceCacheModule {
    @Binds
    abstract fun bindPlaceCache(impl: InMemoryPlaceCache): PlaceCache
}
