package com.nothingmaps.feature.navigation.radar

import android.content.Context
import android.util.Log
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.SpeedCamera
import com.nothingmaps.core.model.SpeedCameraKind
import com.nothingmaps.core.model.SpeedCameraRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Radares de España empaquetados en `assets/radares-es.json` (DGT + Catalunya + OSM ya fusionados, ver
 * `tools/radares/build_radars.py`). Se carga una vez y perezosamente, en una rejilla de 0,1° para que las consultas por
 * rectángulo (ruta o pantalla) cuesten poco.
 */
@Singleton
class AssetSpeedCameraRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeedCameraRepository {

    private val mutex = Mutex()
    private var grid: Map<Long, List<SpeedCamera>>? = null

    override suspend fun inBounds(south: Double, west: Double, north: Double, east: Double): List<SpeedCamera> {
        val cells = index()
        val out = mutableListOf<SpeedCamera>()
        for (la in cell(south)..cell(north)) {
            for (lo in cell(west)..cell(east)) {
                cells[key(la, lo)]?.forEach { c ->
                    val p = c.position
                    if (p.lat in south..north && p.lon in west..east) out += c
                }
            }
        }
        return out
    }

    private suspend fun index(): Map<Long, List<SpeedCamera>> = grid ?: mutex.withLock {
        grid ?: withContext(Dispatchers.IO) { load() }.also { grid = it }
    }

    private fun load(): Map<Long, List<SpeedCamera>> {
        val text = runCatching { context.assets.open(ASSET).bufferedReader().use { it.readText() } }
            .onFailure { Log.w(TAG, "sin $ASSET", it) }
            .getOrNull() ?: return emptyMap()
        val json = JSONObject(text)
        val all = buildList {
            json.optJSONArray("f")?.forEachArray { a ->
                add(SpeedCamera(LatLng(a.getDouble(0), a.getDouble(1)), SpeedCameraKind.FIJO, a.optInt(2).takeIf { it > 0 }, a.optInt(3, -1).takeIf { it >= 0 }))
            }
            json.optJSONArray("s")?.forEachArray { a ->
                add(SpeedCamera(LatLng(a.getDouble(0), a.getDouble(1)), SpeedCameraKind.SEMAFORO))
            }
            json.optJSONArray("t")?.forEachArray { a ->
                add(
                    SpeedCamera(
                        LatLng(a.getDouble(0), a.getDouble(1)), SpeedCameraKind.TRAMO, a.optInt(4).takeIf { it > 0 },
                        end = LatLng(a.getDouble(2), a.getDouble(3)),
                    ),
                )
            }
        }
        Log.i(TAG, "${all.size} radares (${json.optString("v")})")
        return all.groupBy { key(cell(it.position.lat), cell(it.position.lon)) }
    }

    private inline fun JSONArray.forEachArray(block: (JSONArray) -> Unit) {
        for (i in 0 until length()) block(getJSONArray(i))
    }

    private fun cell(deg: Double): Int = floor(deg * 10).toInt()
    private fun key(la: Int, lo: Int): Long = (la.toLong() shl 32) or (lo.toLong() and 0xffffffffL)

    private companion object {
        const val ASSET = "radares-es.json"
        const val TAG = "Radares"
    }
}
