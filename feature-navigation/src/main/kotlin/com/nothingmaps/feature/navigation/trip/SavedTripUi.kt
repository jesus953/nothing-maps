package com.nothingmaps.feature.navigation.trip

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.domain.trips.track
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import java.time.Instant
import java.time.ZoneId

/** Fila de la lista de recorridos del historial (pestaña «Rutas»). */
data class TripRowUi(
    val id: String,
    val mode: TravelMode,
    val title: String,
    val subtitle: String,   // «27 sept, 04:18 · 12,4 km · 48 min»
    val saved: Boolean = false,   // con nombre (`savedName`): sale en Guardados → Rutas guardadas (G.6)
)

fun SavedTrip.toRowUi(format: FormatUseCase, zone: ZoneId): TripRowUi = TripRowUi(
    id = id,
    mode = mode,
    // Las rutas con nombre (G.6) enseñan su nombre en lugar del lugar.
    title = savedName?.takeIf { it.isNotBlank() } ?: destinationName?.takeIf { it.isNotBlank() } ?: defaultTripTitle(mode),
    subtitle = "${shortDateTime(endedAtMs, zone)} · ${format.distance(distanceM)} · ${format.duration(movingTimeS)}",
    saved = !savedName.isNullOrBlank(),
)

/** Título de un recorrido sin destino. */
fun defaultTripTitle(mode: TravelMode): String = when (mode) {
    TravelMode.BICI -> tr(es = "Ruta en bici", en = "Bike ride", pt = "Passeio de bike", ptPt = "Passeio de bicicleta")
    TravelMode.PIE -> tr(es = "Paseo", en = "Walk", pt = "Caminhada")
    TravelMode.COCHE -> tr(es = "Ruta en coche", en = "Drive", pt = "Viagem de carro")
}

/**
 * El mismo resumen de fin de ruta para un viaje guardado: los 4 datos, la altimetría si se guardó (bici y a pie) y
 * la traza completa para el zoom out (aquí también en coche: en el historial no hay otro mapa que enseñar).
 */
fun SavedTrip.toTripEndUi(format: FormatUseCase): TripEndUi {
    val points = track
    val summary = TripSummary(distanceM, movingTimeS, elapsedS, avgSpeedKmh, maxSpeedKmh, points)
    return TripEndUi(
        arrived = arrived,
        stats = summary.toStats(format),
        elevation = if (mode != TravelMode.COCHE) elevation?.toTripElevationUi(format) else null,
        trace = tripTraceUi(mode, points),
    )
}

/**
 * «27 sept, 04:18» en español, «Sep 27, 04:18» en inglés y «27 set, 04:18» en portugués (abreviaturas fijas para no
 * depender de los datos de idioma del sistema). Siempre reloj de 24 h.
 */
fun shortDateTime(epochMs: Long, zone: ZoneId, lang: Lang = Lang.current): String {
    val time = Instant.ofEpochMilli(epochMs).atZone(zone)
    val i = time.monthValue - 1
    val clock = "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
    return when (lang) {
        Lang.ES -> "${time.dayOfMonth} ${SPANISH_MONTHS[i]}, $clock"
        Lang.EN -> "${ENGLISH_MONTHS[i]} ${time.dayOfMonth}, $clock"
        Lang.PT, Lang.PT_PT -> "${time.dayOfMonth} ${PORTUGUESE_MONTHS[i]}, $clock"
    }
}

private val SPANISH_MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")
private val ENGLISH_MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val PORTUGUESE_MONTHS = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
