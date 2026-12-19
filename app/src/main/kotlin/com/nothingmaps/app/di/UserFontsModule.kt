package com.nothingmaps.app.di

import com.nothingmaps.app.data.AndroidUserFontsRepository
import com.nothingmaps.core.model.UserFontsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** G.17 (cambio del cliente 2026-09-27 §3): fuentes elegidas por el usuario en Ajustes §9.9. */
@Module
@InstallIn(SingletonComponent::class)
abstract class UserFontsModule {
    @Binds
    @Singleton
    abstract fun bindUserFontsRepository(impl: AndroidUserFontsRepository): UserFontsRepository

    companion object {
        // Faltaba en el grafo de Hilt: `AndroidUserFontsRepository(context, prefs, io: CoroutineDispatcher =
        // Dispatchers.IO)` no tiene proveedor para `io` (Dagger ignora el valor por defecto del parámetro), así
        // que `:app:assembleGenericDebug` no compilaba (Dagger/MissingBinding) en cuanto algo llegaba a inyectar
        // `UserFontsRepository` (antes de este encargo nada lo hacía todavía). Sin cualificador: es el único sitio
        // de `:app` que pide un `CoroutineDispatcher` sin cualificar.
        @Provides
        fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}
