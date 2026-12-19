package com.nothingmaps.feature.navigation.service.di

import com.nothingmaps.core.domain.navigation.DefaultNavigationEngine
import com.nothingmaps.core.domain.routes.InMemoryRouteSelectionStore
import com.nothingmaps.core.model.NavigationEngine
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.RouteSelectionStore
import com.nothingmaps.core.model.RoutingRepository
import android.content.Context
import com.nothingmaps.feature.navigation.record.AndroidRecordingServiceLauncher
import com.nothingmaps.feature.navigation.record.RecordingCheckpointStore
import com.nothingmaps.feature.navigation.record.RecordingServiceLauncher
import com.nothingmaps.feature.navigation.service.AndroidNavigationSessionController
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Alcance de aplicación del motor de navegación (D-28: `@Singleton` con `@ApplicationScope`). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object NavigationModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideNavigationEngine(routing: RoutingRepository, @ApplicationScope scope: CoroutineScope): NavigationEngine =
        DefaultNavigationEngine(routing, scope)

    /** Grabación libre en curso guardada en disco para sobrevivir a la muerte del proceso (revisión, punto 4). */
    @Provides
    @Singleton
    fun provideRecordingCheckpointStore(@ApplicationContext context: Context): RecordingCheckpointStore =
        RecordingCheckpointStore(File(context.filesDir, "recording/checkpoint.json"))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NavigationBindingsModule {
    @Binds
    abstract fun bindNavigationSessionController(impl: AndroidNavigationSessionController): NavigationSessionController

    /** Radares de la navegación en curso, compartidos por el móvil y el coche (A1). */
    @Binds
    abstract fun bindRadarFeed(impl: com.nothingmaps.feature.navigation.radar.RadarController): com.nothingmaps.core.model.RadarFeed

    /** Silencio de Hera compartido con el coche (el `altavoz` de su tira de navegación). */
    @Binds
    abstract fun bindVoiceMute(impl: com.nothingmaps.feature.navigation.voice.NavVoice): com.nothingmaps.core.model.VoiceMute

    /** Resumen del viaje para la pantalla de llegada del coche. */
    @Binds
    abstract fun bindTripSummarySource(impl: com.nothingmaps.feature.navigation.trip.TripTracker): com.nothingmaps.core.domain.navigation.TripSummarySource

    @Binds
    abstract fun bindSpeedCameraRepository(impl: com.nothingmaps.feature.navigation.radar.AssetSpeedCameraRepository): com.nothingmaps.core.model.SpeedCameraRepository

    // Compartido con el planificador (Steps/Iniciar, brief §2.6): se ata aquí porque `:core-model` no
    // tiene Hilt. Si el planificador añade su propio binding para el mismo tipo, habrá que unificar.
    @Binds
    abstract fun bindRouteSelectionStore(impl: InMemoryRouteSelectionStore): RouteSelectionStore

    @Binds
    abstract fun bindRecordingServiceLauncher(impl: AndroidRecordingServiceLauncher): RecordingServiceLauncher
}
