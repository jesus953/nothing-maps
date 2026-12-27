package com.nothingmaps.core.map

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.maplibre.android.log.Logger
import org.maplibre.android.log.LoggerDefinition

/**
 * Diagnóstico del mapa en builds depurables (no hay adb ni emulador): recoge los avisos y errores de
 * MapLibre y los hitos de carga (mapa listo, estilo cargado, primer frame) para pintarlos sobre el mapa.
 */
object MapDebugLog {
    private const val MAX_LINES = 8
    /** Lo que dura un aviso en pantalla: antes se quedaba para siempre tapando el mapa (cliente, 27-dic). */
    internal const val LINE_TTL_MS = 12_000L
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    @Volatile private var installed = false
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * Fallos de red (sin cobertura, itinerancia, DNS, tiempo de espera): son lo normal al moverse y MapLibre reintenta
     * solo. No se pintan sobre el mapa; solo van a logcat.
     */
    internal fun isNetworkNoise(line: String): Boolean =
        NETWORK_NOISE.any { line.contains(it, ignoreCase = true) }

    private val NETWORK_NOISE = listOf(
        "Failed to load tile", "Failed to load source", "Failed to load glyph", "Failed to load sprite",
        "Unable to resolve host", "No address associated", "timeout", "timed out", "Failed to connect",
        "Connection reset", "connection abort", "Network is unreachable", "SSLException", "SocketException",
        "unexpected end of stream", "HTTP status code 5", "HTTP status code 429",
    )

    fun isEnabled(context: Context) = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun install(context: Context) {
        if (installed || !isEnabled(context)) return
        installed = true
        Logger.setLoggerDefinition(object : LoggerDefinition {
            override fun v(tag: String, msg: String) = Unit
            override fun v(tag: String, msg: String, tr: Throwable?) = Unit
            override fun d(tag: String, msg: String) = Unit
            override fun d(tag: String, msg: String, tr: Throwable?) = Unit
            override fun i(tag: String, msg: String) { Log.i(tag, msg) }
            override fun i(tag: String, msg: String, tr: Throwable?) { Log.i(tag, msg, tr) }
            override fun w(tag: String, msg: String) { add("W $msg") }
            override fun w(tag: String, msg: String, tr: Throwable?) { add("W $msg ${tr?.message.orEmpty()}") }
            override fun e(tag: String, msg: String) { add("E $msg") }
            override fun e(tag: String, msg: String, tr: Throwable?) { add("E $msg ${tr?.message.orEmpty()}") }
        })
    }

    /** Hitos de carga: solo a logcat, no a la pantalla. */
    fun trace(line: String) { Log.i("NothingMap", line) }

    fun add(line: String) {
        Log.w("NothingMap", line)
        // Las peticiones de teselas canceladas al mover el mapa son normales: no son errores. Incluye la cancelación
        // de HTTP/2 («stream was reset: CANCEL»), que salía en el resumen de una ruta al encuadrar la traza.
        if (line.contains("cancel", ignoreCase = true)) return
        // Las miniaturas de Guardados (MapSnapshotter, ~112 dp) no tienen sitio para los créditos y MapLibre avisa;
        // los créditos de OSM/OpenFreeMap ya están en Ajustes → Acerca de (§15). No es un error.
        if (line.contains("Could not generate attribution", ignoreCase = true)) return
        if (isNetworkNoise(line)) return
        val shown = line.take(160)
        _lines.update { (it + shown).takeLast(MAX_LINES) }
        // Cada aviso se retira solo a los [LINE_TTL_MS] (el más antiguo con ese texto).
        runCatching { mainHandler.postDelayed({ expire(shown) }, LINE_TTL_MS) }
    }

    internal fun expire(shown: String) {
        _lines.update { current ->
            val i = current.indexOf(shown)
            if (i < 0) current else current.toMutableList().also { it.removeAt(i) }
        }
    }

    internal fun clearForTest() { _lines.value = emptyList() }
}
