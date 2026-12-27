package com.nothingmaps.feature.search.data.di

import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.PlaceDetailsRepository
import com.nothingmaps.feature.search.data.OsmApi
import com.nothingmaps.feature.search.data.OsmPlaceDetailsRepository
import com.nothingmaps.feature.search.data.PhotonApi
import com.nothingmaps.feature.search.data.PhotonGeocoderRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Cliente HTTP y Retrofit dedicados a Photon (D-25: User-Agent propio, maximo 2 peticiones simultaneas por host). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PhotonHttpClient

/** Cliente HTTP y Retrofit de la API de OpenStreetMap (etiquetas de la ficha): User-Agent propio, tiempos cortos. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OsmHttpClient

@Module
@InstallIn(SingletonComponent::class)
object SearchModule {

    private const val BASE_URL = "https://photon.komoot.io/"
    private const val OSM_BASE_URL = "https://api.openstreetmap.org/"
    // TODO(app): sustituir por BuildConfig.VERSION_NAME cuando :app inyecte un User-Agent compartido (T4.0).
    private const val USER_AGENT = "NothingMaps/0.2"
    private const val MAX_REQUESTS_PER_HOST = 2

    @Provides
    @Singleton
    @PhotonHttpClient
    fun providePhotonOkHttpClient(): OkHttpClient {
        val dispatcher = Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST }
        val userAgentInterceptor = Interceptor { chain ->
            val request = chain.request().newBuilder().header("User-Agent", USER_AGENT).build()
            chain.proceed(request)
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor(userAgentInterceptor)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @PhotonHttpClient
    fun providePhotonRetrofit(@PhotonHttpClient client: OkHttpClient): Retrofit {
        // Json propio de este modulo: evita colisionar con otro Json sin cualificar de otro modulo de datos.
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    @OsmHttpClient
    fun provideOsmOkHttpClient(): OkHttpClient {
        val dispatcher = Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    @OsmHttpClient
    fun provideOsmRetrofit(@OsmHttpClient client: OkHttpClient): Retrofit {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        return Retrofit.Builder()
            .baseUrl(OSM_BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun provideOsmApi(@OsmHttpClient retrofit: Retrofit): OsmApi = retrofit.create(OsmApi::class.java)

    @Provides
    @Singleton
    fun providePhotonApi(@PhotonHttpClient retrofit: Retrofit): PhotonApi = retrofit.create(PhotonApi::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SearchBindingsModule {
    @Binds
    abstract fun bindGeocoderRepository(impl: PhotonGeocoderRepository): GeocoderRepository

    @Binds
    abstract fun bindPlaceDetailsRepository(impl: OsmPlaceDetailsRepository): PlaceDetailsRepository
}
