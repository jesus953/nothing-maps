package com.nothingmaps.core.domain

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.Units
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Unidad de una distancia de la regla D-11 (docs/plan-auto.md §2.1): el coche la pasa a `Distance` de car-app. */
enum class DistanceUnit { METROS, KM_UN_DECIMAL, KM }

/**
 * Distancia ya redondeada según D-11: [amount] es exactamente el número que se pinta («950» m, «1.5» km, «12» km).
 * [FormatUseCase.distanceText] la convierte en el mismo texto que [FormatUseCase.distance].
 */
data class DistanceValue(val amount: Double, val unit: DistanceUnit)

/**
 * Formateo de datos de ruta (brief SS10.1, D-11) con los usos del idioma de la interfaz ([Lang.current]: coma decimal
 * en español y portugués, punto en inglés); [fixedLocale] lo fija, p. ej. en pruebas.
 * Nunca produce mayusculas: la UI las aplica con TextTransform/uppercase() sobre Space Mono.
 */
class FormatUseCase(private val fixedLocale: Locale? = null) {

    private val locale: Locale get() = fixedLocale ?: Lang.current.locale

    private val decimalSeparator: Char get() = DecimalFormatSymbols.getInstance(locale).decimalSeparator

    /** "160 m" (menos de 950 m, redondeo a 10 m) o "1,5 km" / "12 km" (D-11). */
    fun distance(m: Double, units: Units = Units.KM): String = when (units) {
        Units.KM -> distanceKm(m)
        Units.MI -> distanceMi(m)
    }

    /**
     * Valor y unidad de la regla D-11 (kilómetros), sin texto: `m < 950` → [DistanceUnit.METROS] redondeado a 10
     * (949 → 950); `950 ≤ m < 10 000` → [DistanceUnit.KM_UN_DECIMAL] (HALF_UP); `m ≥ 10 000` → [DistanceUnit.KM] entero.
     * [distance] en km es siempre `distanceText(distanceValue(m))`.
     */
    fun distanceValue(m: Double): DistanceValue {
        if (m < 950.0) return DistanceValue((Math.round(m / 10.0) * 10).toDouble(), DistanceUnit.METROS)
        val km = m / 1000.0
        return if (km >= 10.0) {
            DistanceValue(Math.round(km).toDouble(), DistanceUnit.KM)
        } else {
            DistanceValue(round1(km).toDouble(), DistanceUnit.KM_UN_DECIMAL)
        }
    }

    /** Texto de un [DistanceValue]: «950 m», «1,0 km», «12 km». */
    fun distanceText(value: DistanceValue): String = when (value.unit) {
        DistanceUnit.METROS -> "${Math.round(value.amount)} m"
        DistanceUnit.KM_UN_DECIMAL -> "${formatDecimal1(value.amount)} km"
        DistanceUnit.KM -> "${Math.round(value.amount)} km"
    }

    /** Igual que [distance] pero separando valor y unidad, para el big-dot. */
    fun distanceParts(m: Double, units: Units = Units.KM): Pair<String, String> {
        val full = distance(m, units)
        val spaceIndex = full.indexOf(' ')
        return if (spaceIndex < 0) full to "" else full.substring(0, spaceIndex) to full.substring(spaceIndex + 1)
    }

    /** "3 min", "28 min", "1 h 12 min" (minutos redondeados, minimo 1). */
    fun duration(s: Double): String {
        val total = minutes(s)
        if (total < 60) return "$total min"
        val h = total / 60
        val m = total % 60
        return if (m == 0) "$h h" else "$h h $m min"
    }

    /** Cronómetro «h:mm:ss» («0:05:07», «7:09:28», «12:00:00»), segundos truncados; negativos cuentan como 0. */
    fun clockDuration(s: Double): String {
        val total = if (s.isNaN() || s < 0.0) 0L else s.toLong()
        val h = total / 3_600
        val m = (total % 3_600) / 60
        val sec = total % 60
        return "$h:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}"
    }

    /** Minutos redondeados, minimo 1. */
    fun minutes(s: Double): Int = maxOf(1, Math.round(s / 60.0).toInt())

    /** "10:27" (HH:mm, 24 h). */
    fun clock(epochMs: Long, zone: ZoneId): String {
        val time = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalTime()
        return DateTimeFormatter.ofPattern("HH:mm", locale).format(time)
    }

    /** Hora de llegada a partir de ahora + duracion (D-11b: no se guarda, se calcula al pintar). */
    fun arrival(nowMs: Long, durationS: Double, zone: ZoneId): String =
        clock(nowMs + Math.round(durationS * 1000.0), zone)

    /** "+108 m", "-4 m". */
    fun elevationDelta(m: Double): String {
        val rounded = Math.round(m)
        val sign = if (rounded >= 0) "+" else ""
        return "$sign$rounded m"
    }

    /** "24 %" (maxima sobre tramos de 20 m, filtrada con mediana de 3: ver ElevationStatsUseCase). */
    fun grade(pct: Double): String = "${Math.round(pct)} %"

    /** Entero km/h: "38". */
    fun speed(kmh: Double): String = "${Math.round(kmh)}"

    private fun distanceKm(m: Double): String = distanceText(distanceValue(m))

    private fun distanceMi(m: Double): String {
        val feet = m * FEET_PER_METER
        val miles = m / METERS_PER_MILE
        return when {
            miles < 0.1 -> "${Math.round(feet / 10.0) * 10} ft"
            miles < 10.0 -> "${formatDecimal1(miles)} mi"
            else -> "${Math.round(miles)} mi"
        }
    }

    /** Un decimal, redondeo HALF_UP, con la coma del locale. BigDecimal.valueOf evita el ruido binario de Double. */
    private fun formatDecimal1(value: Double): String =
        round1(value).toPlainString().replace('.', decimalSeparator)

    private fun round1(value: Double): BigDecimal = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP)

    private companion object {
        const val FEET_PER_METER = 3.28084
        const val METERS_PER_MILE = 1609.344
    }
}
