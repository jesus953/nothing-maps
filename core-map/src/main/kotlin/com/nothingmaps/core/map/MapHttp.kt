package com.nothingmaps.core.map

import android.content.Context
import com.nothingmaps.map.data.TileSlicingInterceptor
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import java.io.File

/**
 * Arranque de MapLibre con el cliente de red de la app: el mismo de siempre más el troceado de teselas
 * ([TileSlicingInterceptor]). Hay que llamarlo antes de crear cualquier mapa (móvil, coche o miniaturas).
 */
object MapHttp {
    @Volatile private var installed = false

    /** Caché de disco de las teselas madre (z14): de ellas salen, sin red, todas las de más zoom. */
    private const val PARENT_CACHE_BYTES = 96L * 1024 * 1024

    fun install(context: Context) {
        MapLibre.getInstance(context)
        if (installed) return
        synchronized(this) {
            if (installed) return
            val app = context.applicationContext
            val parents = OkHttpClient.Builder()
                .cache(Cache(File(app.cacheDir, "teselas-madre"), PARENT_CACHE_BYTES))
                .build()
            val client = OkHttpClient.Builder()
                // Igual que el cliente por defecto de MapLibre: hasta 20 peticiones a la vez por servidor.
                .dispatcher(Dispatcher().apply { maxRequestsPerHost = 20 })
                .addInterceptor(TileSlicingInterceptor(parents))
                .build()
            HttpRequestUtil.setOkHttpClient(client)
            installed = true
        }
    }
}
