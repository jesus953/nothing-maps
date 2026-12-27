package com.nothingmaps.transit.data.di

import com.nothingmaps.core.model.TransitRepository
import com.nothingmaps.transit.data.MotisApi
import com.nothingmaps.transit.data.TransitousTransitRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Cliente HTTP dedicado a Transitous (User-Agent propio, máximo 2 peticiones simultáneas). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TransitousHttpClient

@Module
@InstallIn(SingletonComponent::class)
object TransitModule {

    // Servicio comunitario (voluntarios), sin clave. Condiciones: User-Agent que identifique a la app (nunca un
    // correo) y enlace visible a https://transitous.org/sources/ donde se enseñen sus datos (TransitSource).
    internal const val BASE_URL = "https://api.transitous.org/"

    // Misma versión que el resto de clientes (RoutingModule/SearchModule = versionName de :app).
    // TODO(app): sustituir por BuildConfig.VERSION_NAME cuando :app inyecte un User-Agent compartido (T4.0).
    internal const val USER_AGENT = "NothingMaps/0.2 (+https://github.com/jesus953/nothing-maps)"
    private const val MAX_REQUESTS_PER_HOST = 2

    /** [extra] solo para pruebas (servidor falso); en la app no se añade nada. */
    internal fun buildClient(vararg extra: Interceptor): OkHttpClient {
        val dispatcher = Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
            .apply { extra.forEach { addInterceptor(it) } }
            // `plan` tarda 1–4 s en el servidor; en móvil con mala cobertura hay que darle margen, pero sin
            // dejar la pantalla colgada: tope total de 25 s por llamada.
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    internal fun buildApi(client: OkHttpClient, baseUrl: String = BASE_URL): MotisApi {
        // Json propio de este módulo: evita colisionar con otro Json sin cualificar de otro módulo de datos.
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            coerceInputValues = true
        }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MotisApi::class.java)
    }

    @Provides
    @Singleton
    @TransitousHttpClient
    fun provideTransitousOkHttpClient(): OkHttpClient = buildClient()

    @Provides
    @Singleton
    fun provideMotisApi(@TransitousHttpClient client: OkHttpClient): MotisApi = buildApi(client)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TransitBindingsModule {
    @Binds
    @Singleton
    abstract fun bindTransitRepository(impl: TransitousTransitRepository): TransitRepository
}
