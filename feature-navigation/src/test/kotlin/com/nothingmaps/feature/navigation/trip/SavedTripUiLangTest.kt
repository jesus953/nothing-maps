package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** Fecha corta, títulos por defecto y etiquetas del resumen en inglés y portugués. */
class SavedTripUiLangTest {

    private val zone = ZoneId.of("Europe/Madrid")
    private val ended = ZonedDateTime.of(2026, 9, 27, 4, 18, 0, 0, zone).toInstant().toEpochMilli()
    private val january = ZonedDateTime.of(2027, 1, 3, 21, 5, 0, 0, zone).toInstant().toEpochMilli()

    private fun <T> withLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun fecha_corta_por_idioma() {
        assertEquals("27 sept, 04:18", shortDateTime(ended, zone, Lang.ES))
        assertEquals("Sep 27, 04:18", shortDateTime(ended, zone, Lang.EN))
        assertEquals("Jan 3, 21:05", shortDateTime(january, zone, Lang.EN))
        assertEquals("27 set, 04:18", shortDateTime(ended, zone, Lang.PT))
        assertEquals("3 jan, 21:05", shortDateTime(january, zone, Lang.PT_PT))
        // Sin idioma explícito sigue a Lang.current.
        assertEquals("Sep 27, 04:18", withLang(Lang.EN) { shortDateTime(ended, zone) })
        assertEquals("27 set, 04:18", withLang(Lang.PT) { shortDateTime(ended, zone) })
    }

    @Test
    fun titulos_por_defecto_por_idioma() {
        withLang(Lang.EN) {
            assertEquals("Bike ride", defaultTripTitle(TravelMode.BICI))
            assertEquals("Walk", defaultTripTitle(TravelMode.PIE))
            assertEquals("Drive", defaultTripTitle(TravelMode.COCHE))
        }
        withLang(Lang.PT) { assertEquals("Passeio de bike", defaultTripTitle(TravelMode.BICI)) }
        withLang(Lang.PT_PT) { assertEquals("Passeio de bicicleta", defaultTripTitle(TravelMode.BICI)) }
        withLang(Lang.ES) { assertEquals("Ruta en bici", defaultTripTitle(TravelMode.BICI)) }
    }

    @Test
    fun etiquetas_de_velocidad_del_resumen() {
        val summary = TripSummary(12_430.0, 48 * 60.0, 55 * 60.0, 15.5, 33.6, listOf(LatLng(37.15, -1.89)))
        val en = withLang(Lang.EN) { summary.toStats(FormatUseCase()) }
        assertEquals(listOf("km/h avg", "km/h max"), en.drop(2).map { it.second })
        val pt = withLang(Lang.PT) { summary.toStats(FormatUseCase()) }
        assertEquals(listOf("km/h média", "km/h máx."), pt.drop(2).map { it.second })
    }
}
