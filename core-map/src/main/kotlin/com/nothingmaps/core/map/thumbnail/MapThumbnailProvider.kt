package com.nothingmaps.core.map.thumbnail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.gson.JsonObject
import com.nothingmaps.core.map.MapDebugLog
import com.nothingmaps.core.map.NothingMapState
import com.nothingmaps.core.map.nothingStyleBuilder
import com.nothingmaps.core.model.LatLng
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshotter
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Minimapas de Guardados (D-48): una foto del estilo Nothing con `MapSnapshotter` a z16, centrada en el punto y con el
 * punto de destino de miniatura (§7.3, sprite `dest-dot`), guardada como PNG en `cacheDir/thumbs/` y servida del
 * disco a partir de ahí. Nada de un `MapView` por tarjeta. Sin red y sin caché devuelve null: la UI pinta el
 * sustituto (recuadro `g14` con el punto, ver [MapThumbnail]).
 *
 * Las fotos se hacen de una en una (cada `MapSnapshotter` carga el estilo y las teselas: varias a la vez solo
 * compiten por la red y la GPU) y en el hilo principal, como pide MapLibre.
 */
@Singleton
class MapThumbnailProvider @Inject constructor(@ApplicationContext private val context: Context) {

    private val cache = ThumbnailCache(File(context.cacheDir, THUMBS_DIR))
    private val snapshots = Mutex()

    /** Miniatura de [sizePx]×[sizePx] píxeles centrada en [point]; null si no se puede hacer (sin red, error). */
    suspend fun thumbnail(point: LatLng, sizePx: Int, zoom: Double = DEFAULT_ZOOM): ImageBitmap? {
        if (sizePx <= 0) return null
        val file = cache.fileFor(point, sizePx, zoom)
        readCached(file)?.let { return it }
        return snapshots.withLock {
            readCached(file)?.let { return@withLock it } // otra petición igual la acaba de hacer
            val bitmap = withContext(Dispatchers.Main) {
                withTimeoutOrNull(SNAPSHOT_TIMEOUT_MS) { snapshot(point, sizePx, zoom) }
            } ?: return@withLock null
            withContext(Dispatchers.IO) { cache.write(file, bitmap) }
            bitmap.asImageBitmap()
        }
    }

    private suspend fun readCached(file: File): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext null
        BitmapFactory.decodeFile(file.path)?.asImageBitmap()
    }

    private suspend fun snapshot(point: LatLng, sizePx: Int, zoom: Double): Bitmap? {
        com.nothingmaps.core.map.MapHttp.install(context)
        val density = context.resources.displayMetrics.density
        // El snapshotter mide en dp y multiplica por pixelRatio: se reparte para dar exactamente sizePx.
        val sizeDp = max(1, (sizePx / density).roundToInt())
        val options = MapSnapshotter.Options(sizeDp, sizeDp)
            .withPixelRatio(sizePx / sizeDp.toFloat())
            .withStyleBuilder(nothingStyleBuilder(context))
            .withCameraPosition(
                CameraPosition.Builder()
                    .target(org.maplibre.android.geometry.LatLng(point.lat, point.lon))
                    .zoom(zoom)
                    .bearing(0.0)
                    .tilt(0.0)
                    .build(),
            )
            .withLogo(false)
        val snapshotter = MapSnapshotter(context, options)
        snapshotter.setObserver(object : MapSnapshotter.Observer {
            override fun onDidFinishLoadingStyle() {
                // El punto de destino de miniatura (§7.3) con el mismo sprite y la misma capa que el mapa.
                val dot = JsonObject().apply { addProperty("kind", "dest-dot") }
                (snapshotter.getSource(NothingMapState.MARKERS_SOURCE) as? GeoJsonSource)
                    ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat), dot))
            }

            override fun onStyleImageMissing(imageName: String) = Unit
        })
        return try {
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { snapshotter.cancel() }
                snapshotter.start(
                    { snapshot -> if (cont.isActive) cont.resume(snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)) },
                    { error ->
                        MapDebugLog.trace("miniatura: $error")
                        if (cont.isActive) cont.resume(null)
                    },
                )
            }
        } finally {
            snapshotter.cancel()
        }
    }

    internal companion object {
        const val THUMBS_DIR = "thumbs"
        const val DEFAULT_ZOOM = 16.0
        private const val SNAPSHOT_TIMEOUT_MS = 20_000L
    }
}

/**
 * Caché en disco de las miniaturas (D-48): un PNG por coordenada a 5 decimales, zoom y tamaño. [STYLE_TAG] va en el
 * nombre para que un estilo nuevo no sirva fotos viejas. Pura (java.io): se prueba en JVM.
 */
internal class ThumbnailCache(private val dir: File) {

    fun fileFor(point: LatLng, sizePx: Int, zoom: Double): File =
        File(dir, String.format(Locale.ROOT, "%s_%.5f_%.5f_z%.1f_%d.png", STYLE_TAG, point.lat, point.lon, zoom, sizePx))

    /** Escribe primero en un temporal y lo renombra: un PNG a medias nunca queda con el nombre bueno. */
    fun write(file: File, bitmap: Bitmap) {
        writeAtomically(file) { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    fun writeAtomically(file: File, writer: (java.io.OutputStream) -> Unit) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use(writer)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    internal companion object {
        const val STYLE_TAG = "v1"
    }
}
