package com.nothingmaps.core.domain.transit

import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.TransitMode
import com.nothingmaps.core.model.TransitTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** De dónde salen los datos de transporte: hay que enseñarlo con enlace allí donde se pinten. */
object TransitSource {
    const val NAME = "Transitous"
    const val URL = "https://transitous.org/sources/"
}

/**
 * Los textos de transporte que comparten el planificador y la ficha de la parada, para que digan lo mismo
 * con las mismas palabras. Sin Context: usa [tr].
 */
object TransitText {
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

    fun modeName(mode: TransitMode): String = when (mode) {
        TransitMode.METRO -> tr("Metro", "Metro", "Metrô", ptPt = "Metro")
        TransitMode.TREN -> tr("Tren", "Train", "Trem", ptPt = "Comboio")
        TransitMode.TRANVIA -> tr("Tranvía", "Tram", "Bonde", ptPt = "Elétrico")
        TransitMode.BUS -> tr("Autobús", "Bus", "Ônibus", ptPt = "Autocarro")
        TransitMode.AUTOCAR -> tr("Autocar", "Coach", "Ônibus rodoviário", ptPt = "Autocarro expresso")
        TransitMode.FERRY -> tr("Ferri", "Ferry", "Balsa", ptPt = "Ferry")
        TransitMode.TELEFERICO -> tr("Teleférico", "Cable car", "Teleférico")
        TransitMode.OTRO -> tr("Transporte", "Transit", "Transporte")
    }

    /** «14:26» en la zona de la parada (o la del móvil si la parada no la trae). */
    fun clock(epochMs: Long, zoneId: String?): String = CLOCK.format(Instant.ofEpochMilli(epochMs).atZone(zone(zoneId)))

    /** «ahora», «en 3 min»; a partir de una hora, la hora de reloj. */
    fun departsIn(nowMs: Long, epochMs: Long, zoneId: String?): String {
        val min = Math.floorDiv(epochMs - nowMs + 30_000L, 60_000L)
        return when {
            min <= 0L -> tr("ahora", "now", "agora")
            min < 60L -> tr("en $min min", "in $min min", "em $min min")
            else -> clock(epochMs, zoneId)
        }
    }

    /** «+3 min» / «-1 min»; null si va a su hora o no hay tiempo real. */
    fun delay(time: TransitTime): String? = time.delayMin.takeIf { it != 0 }?.let { if (it > 0) "+$it min" else "$it min" }

    /** «hacia Siebenhirten». */
    fun toward(headsign: String): String = tr("hacia $headsign", "to $headsign", "para $headsign")

    /** «Andén 2». */
    fun platform(track: String): String = tr("Andén $track", "Platform $track", "Plataforma $track", ptPt = "Linha $track")

    /** «3 paradas», «1 parada». */
    fun stops(n: Int): String = if (n == 1) tr("1 parada", "1 stop", "1 parada", ptPt = "1 paragem")
    else tr("$n paradas", "$n stops", "$n paradas", ptPt = "$n paragens")

    /** «Sin transbordos», «1 transbordo», «2 transbordos». */
    fun transfers(n: Int): String = when (n) {
        0 -> tr("Sin transbordos", "No changes", "Sem baldeação", ptPt = "Sem transbordos")
        1 -> tr("1 transbordo", "1 change", "1 baldeação", ptPt = "1 transbordo")
        else -> tr("$n transbordos", "$n changes", "$n baldeações", ptPt = "$n transbordos")
    }

    fun cancelled(): String = tr("Cancelado", "Cancelled", "Cancelado")

    fun zone(zoneId: String?): ZoneId =
        zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
}
