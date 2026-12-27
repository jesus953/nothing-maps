package com.nothingmaps.feature.routes.data.di

import com.nothingmaps.core.model.RoutingRepository
import com.nothingmaps.feature.routes.data.UserAgentInterceptor
import com.nothingmaps.feature.routes.data.ValhallaApi
import com.nothingmaps.feature.routes.data.ValhallaRoutingRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Cliente HTTP y Retrofit dedicados a Valhalla (D-25: User-Agent propio, maximo 2 peticiones simultaneas por host). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ValhallaHttpClient

@Module
@InstallIn(SingletonComponent::class)
object RoutingModule {

    // Servidor publico FOSSGIS (brief SS2). Para uso publicado hara falta un servidor propio (D-25, fuera de alcance).
    private const val BASE_URL = "https://valhalla1.openstreetmap.de/"

    // TODO(app): sustituir por BuildConfig.VERSION_NAME cuando :app inyecte un User-Agent compartido (T4.0).
    private const val USER_AGENT = "NothingMaps/0.2"
    private const val MAX_REQUESTS_PER_HOST = 2

    @Provides
    @Singleton
    fun provideValhallaJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    @ValhallaHttpClient
    fun provideValhallaOkHttpClient(): OkHttpClient {
        val dispatcher = Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor(UserAgentInterceptor(USER_AGENT))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @ValhallaHttpClient
    fun provideValhallaRetrofit(@ValhallaHttpClient client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun provideValhallaApi(@ValhallaHttpClient retrofit: Retrofit): ValhallaApi = retrofit.create(ValhallaApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RoutingBindingsModule {
    @Binds
    abstract fun bindRoutingRepository(impl: ValhallaRoutingRepository): RoutingRepository
}
