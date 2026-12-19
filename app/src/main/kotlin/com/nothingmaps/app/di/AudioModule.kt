package com.nothingmaps.app.di

import android.content.Context
import com.nothingmaps.core.ui.audio.HeraClips
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Un solo reproductor de las frases de Hera para toda la app: la voz de Buscar y los avisos de radar hacen cola. */
@Module
@InstallIn(SingletonComponent::class)
object AudioModule {
    @Provides
    @Singleton
    fun provideHeraClips(@ApplicationContext context: Context): HeraClips = HeraClips(context)
}
