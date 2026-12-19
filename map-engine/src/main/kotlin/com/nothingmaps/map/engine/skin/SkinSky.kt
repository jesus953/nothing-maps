package com.nothingmaps.map.engine.skin

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** Climas de las skins dinámicas (brief de skins §2.5). */
enum class SkinWeather(val id: String) {
    CLEAR("clear"), CLOUDY("cloudy"), RAIN("rain"), FOG("fog"), SNOW("snow"), STORM("storm");

    companion object {
        fun of(id: String): SkinWeather? = entries.firstOrNull { it.id == id }

        /** `weather_code` de Open-Meteo (WMO) → clima de la skin. */
        fun ofWeatherCode(code: Int): SkinWeather = when (code) {
            0, 1 -> CLEAR
            2, 3 -> CLOUDY
            45, 48 -> FOG
            in 51..67, in 80..82 -> RAIN
            in 71..77, 85, 86 -> SNOW
            in 95..99 -> STORM
            else -> CLOUDY
        }
    }
}

/** Cálculo astronómico sin red: dónde está el sol para un sitio y un instante. Puro (se prueba en la JVM). */
object SkinSky {
    /**
     * Altitud del sol en grados sobre el horizonte (negativa = de noche) en ([lat], [lon]) en el instante
     * [epochMs]. Fórmula aproximada de NOAA: error de décimas de grado, de sobra para elegir paleta.
     */
    fun sunAltitudeDeg(lat: Double, lon: Double, epochMs: Long): Double {
        val days = epochMs / 86_400_000.0 - 10957.5 // días desde J2000.0
        val meanLon = Math.toRadians((280.460 + 0.9856474 * days) % 360.0)
        val meanAnom = Math.toRadians((357.528 + 0.9856003 * days) % 360.0)
        val eclLon = meanLon + Math.toRadians(1.915) * sin(meanAnom) + Math.toRadians(0.020) * sin(2 * meanAnom)
        val obliq = Math.toRadians(23.439 - 0.0000004 * days)
        val decl = asin(sin(obliq) * sin(eclLon))
        val ra = kotlin.math.atan2(cos(obliq) * sin(eclLon), cos(eclLon))
        val gmst = (18.697374558 + 24.06570982441908 * days) % 24.0
        val hourAngle = Math.toRadians(((gmst * 15.0 + lon) % 360.0)) - ra
        val la = Math.toRadians(lat)
        return Math.toDegrees(asin(sin(la) * sin(decl) + cos(la) * cos(decl) * cos(hourAngle)))
    }

    /** true si el sol está subiendo en ese instante (amanecer) y false si baja (atardecer). */
    fun sunRising(lat: Double, lon: Double, epochMs: Long): Boolean =
        sunAltitudeDeg(lat, lon, epochMs + 600_000L) > sunAltitudeDeg(lat, lon, epochMs)

    /** El instante de HOY en que el reloj local de [zone] marca [hour] (0..24, con decimales). */
    fun todayAt(hour: Float, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = nowMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis + (hour.coerceIn(0f, 24f) * 3_600_000f).toLong()
    }
}
