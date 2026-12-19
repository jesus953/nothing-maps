package com.nothingmaps.core.domain

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatUseCaseTest {
    private val format = FormatUseCase()
    private val zone = ZoneId.of("Europe/Madrid")

    @Test
    fun distancia_158m_redondea_a_160m() {
        assertEquals("160 m", format.distance(158.0))
    }

    @Test
    fun distancia_949m_redondea_a_950m() {
        assertEquals("950 m", format.distance(949.0))
    }

    @Test
    fun distancia_950m_es_1_0km() {
        assertEquals("1,0 km", format.distance(950.0))
    }

    @Test
    fun distancia_1480m_es_1_5km() {
        assertEquals("1,5 km", format.distance(1480.0))
    }

    @Test
    fun distancia_12400m_es_12km_sin_decimal() {
        assertEquals("12 km", format.distance(12_400.0))
    }

    @Test
    fun distance_parts_separa_valor_y_unidad() {
        assertEquals("160" to "m", format.distanceParts(158.0))
        assertEquals("1,5" to "km", format.distanceParts(1480.0))
    }

    @Test
    fun duracion_20s_es_1min_minimo() {
        assertEquals("1 min", format.duration(20.0))
    }

    @Test
    fun duracion_4320s_es_1h12min() {
        assertEquals("1 h 12 min", format.duration(4_320.0))
    }

    @Test
    fun duracion_exacta_en_horas_sin_minutos_sobrantes() {
        assertEquals("2 h", format.duration(7_200.0))
    }

    @Test
    fun minutes_minimo_1() {
        assertEquals(1, format.minutes(1.0))
        assertEquals(1, format.minutes(20.0))
        assertEquals(72, format.minutes(4_320.0))
    }

    @Test
    fun clock_formatea_hhmm_24h() {
        // 2024-01-01T10:27:00+01:00 (invierno, Europe/Madrid = UTC+1)
        val epochMs = 1_704_101_220_000L
        assertEquals("10:27", format.clock(epochMs, zone))
    }

    @Test
    fun arrival_suma_duracion_a_ahora() {
        val epochMs = 1_704_101_220_000L // 10:27:00
        assertEquals("11:27", format.arrival(epochMs, 3_600.0, zone))
    }

    @Test
    fun elevation_delta_positivo_lleva_signo_mas() {
        assertEquals("+108 m", format.elevationDelta(108.0))
    }

    @Test
    fun elevation_delta_negativo() {
        assertEquals("-4 m", format.elevationDelta(-4.0))
    }

    @Test
    fun grade_redondea_a_entero_con_espacio_antes_del_porcentaje() {
        assertEquals("24 %", format.grade(24.4))
    }

    @Test
    fun speed_entero_kmh() {
        assertEquals("38", format.speed(38.4))
    }

    // --- distanceValue (T9.3, plan-auto §2.1, D-34): misma regla D-11 que distance() ---

    @Test
    fun distance_value_949m_es_950_metros() {
        assertEquals(DistanceValue(950.0, DistanceUnit.METROS), format.distanceValue(949.0))
    }

    @Test
    fun distance_value_950m_es_1_0_km_con_decimal() {
        assertEquals(DistanceValue(1.0, DistanceUnit.KM_UN_DECIMAL), format.distanceValue(950.0))
    }

    @Test
    fun distance_value_158m_1480m_9949m_10000m_12400m() {
        assertEquals(DistanceValue(160.0, DistanceUnit.METROS), format.distanceValue(158.0))
        assertEquals(DistanceValue(1.5, DistanceUnit.KM_UN_DECIMAL), format.distanceValue(1_480.0))
        assertEquals(DistanceValue(9.9, DistanceUnit.KM_UN_DECIMAL), format.distanceValue(9_949.0))
        assertEquals(DistanceValue(10.0, DistanceUnit.KM), format.distanceValue(10_000.0))
        assertEquals(DistanceValue(12.0, DistanceUnit.KM), format.distanceValue(12_400.0))
    }

    @Test
    fun distance_value_cero_y_negativo_en_metros() {
        assertEquals(DistanceValue(0.0, DistanceUnit.METROS), format.distanceValue(0.0))
        assertEquals(DistanceUnit.METROS, format.distanceValue(-3.0).unit)
    }

    /** Test obligatorio de plan-auto §2.1: para todo m, distance(m) es el texto de distanceValue(m). */
    @Test
    fun distance_es_siempre_el_texto_de_distance_value() {
        for (m in sampleMeters()) {
            val value = format.distanceValue(m)
            assertEquals(format.distance(m), format.distanceText(value), "m = $m")
            // Y ese texto es el de la regla D-11 original (implementación de referencia, independiente).
            assertEquals(referenceD11(m), format.distance(m), "m = $m")
            // El número del coche (Distance.amount) es el mismo que se lee en el texto del móvil.
            val numberInText = format.distance(m).substringBefore(' ').replace(',', '.').toDouble()
            assertEquals(numberInText, value.amount, "m = $m")
        }
    }

    /** Todos los metros enteros hasta 20 km, fracciones alrededor de los cortes y valores grandes. */
    private fun sampleMeters(): Sequence<Double> {
        val integers = (0..20_000).asSequence().map { it.toDouble() }
        val edges = listOf(5.0, 945.0, 949.0, 950.0, 1_050.0, 1_450.0, 9_950.0, 9_999.0, 10_000.0, 10_500.0)
            .asSequence()
            .flatMap { e -> sequenceOf(e - 0.5, e - 0.001, e, e + 0.001, e + 0.5) }
        val fractional = (0 until 5_000).asSequence().map { it * 3.7 + 0.123 }
        val large = sequenceOf(25_499.9, 25_500.0, 99_999.0, 1_234_567.0)
        return integers + edges + fractional + large
    }

    /** Copia literal de la regla D-11 antes de T9.3, para que el test no se compare consigo mismo. */
    private fun referenceD11(m: Double): String {
        if (m < 950.0) return "${Math.round(m / 10.0) * 10} m"
        val km = m / 1000.0
        if (km >= 10.0) return "${Math.round(km)} km"
        val rounded = java.math.BigDecimal.valueOf(km).setScale(1, java.math.RoundingMode.HALF_UP)
        return "${rounded.toPlainString().replace('.', ',')} km"
    }

    @Test
    fun cronometro_h_mm_ss() {
        assertEquals("0:00:00", format.clockDuration(0.0))
        assertEquals("0:00:59", format.clockDuration(59.9))    // trunca, no redondea: no se adelanta
        assertEquals("0:05:07", format.clockDuration(307.0))
        assertEquals("1:00:00", format.clockDuration(3_600.0))
        assertEquals("7:09:28", format.clockDuration(7 * 3_600.0 + 9 * 60 + 28))
        assertEquals("12:00:00", format.clockDuration(43_200.0))
        assertEquals("0:00:00", format.clockDuration(-3.0))
        assertEquals("0:00:00", format.clockDuration(Double.NaN))
    }
}
