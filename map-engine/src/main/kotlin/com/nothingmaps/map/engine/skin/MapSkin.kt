package com.nothingmaps.map.engine.skin

import com.nothingmaps.map.engine.TileMeshBuilder

/**
 * Lo que el contexto dinámico (brief de skins §2.5) le da a la skin en cada fotograma. En la fase 2 solo se usa la
 * hora; el resto de entradas llega en la fase 4.
 */
class SkinContext(
    /** Altitud del sol en grados (negativa = bajo el horizonte). */
    val sunAltitudeDeg: Float = 45f,
    /** true si el sol está subiendo (amanecer) y false si baja (atardecer). */
    val sunRising: Boolean = false,
    /** Pesos del clima, 0..1, ya interpolados (los del prototipo: nubes, lluvia y niebla). */
    val clouds: Float = 0f,
    val rain: Float = 0f,
    val fogginess: Float = 0f,
) {
    companion object {
        /** Pesos (nubes, lluvia, niebla) de cada clima: la tabla `WX` del prototipo. */
        fun weights(weather: SkinWeather): FloatArray = when (weather) {
            SkinWeather.CLEAR -> floatArrayOf(0f, 0f, 0f)
            SkinWeather.CLOUDY, SkinWeather.SNOW -> floatArrayOf(1f, 0f, 0.15f)
            SkinWeather.RAIN, SkinWeather.STORM -> floatArrayOf(0.8f, 1f, 0.35f)
            SkinWeather.FOG -> floatArrayOf(0.4f, 0f, 1f)
        }
    }
}

/** Colores y niebla ya interpolados para un fotograma. */
class SkinFrame(
    /** [MAX_MATERIALS] colores RGBA lineales 0..1, uno por material del [TileMeshBuilder] de la skin. */
    val palette: FloatArray,
    /** Color de la niebla y del fondo (RGB 0..1). */
    val fog: FloatArray,
    /** Niebla lineal en múltiplos de la distancia cámara→punto mirado: empieza en [fogNear] y tapa en [fogFar]. */
    val fogNear: Float,
    val fogFar: Float,
    /** Fracción superior de la pantalla con el degradado de bruma hacia [fog] (0 = sin degradado). */
    val hazeTop: Float,
    /** Luz de los materiales iluminados: hemisférica + direccional (brief §4.1). */
    val ambient: Float,
    val directional: Float,
    /** Fondo de fuera del panel del mapa: degradado radial de [bgB] (arriba) a [bgA]. RGB 0..1. */
    val bgA: FloatArray = floatArrayOf(0f, 0f, 0f),
    val bgB: FloatArray = floatArrayOf(0f, 0f, 0f),
    /** Opacidad del glow de la ruta. */
    val routeGlow: Float = 0.25f,
    /** Cuánta lluvia se pinta, 0..1. */
    val rain: Float = 0f,
    /** Acabado de cristal del panel (brillo arriba, tinte abajo), 0..1. */
    val gloss: Float = 0f,
    /** Desenfoque del mapa, en píxeles lógicos de radio en primer plano (crece con la distancia); 0 = nítido. */
    val blur: Float = 0f,
) {
    companion object {
        const val MAX_MATERIALS = 16
    }
}

/**
 * Una skin del motor propio. La geometría sale de [builder] (en hilos de fondo) con índices de material; los
 * colores los pone [frame] cada fotograma, así la paleta puede cambiar con la hora y el clima sin regenerar nada.
 */
interface MapSkin {
    /** "minimap" | "blocks". (La skin "nothing" no pasa por este motor: sigue en MapLibre.) */
    val id: String
    val displayName: String
    val builder: TileMeshBuilder

    /** Materiales a los que se les aplica la luz (bit i = material i). */
    val litMaterials: Int

    /** Inclinación y campo de visión con los que se ve bien la skin cuando nadie conduce la cámara. */
    val defaultPitch: Double
    val defaultFov: Double

    fun frame(ctx: SkinContext): SkinFrame
}
