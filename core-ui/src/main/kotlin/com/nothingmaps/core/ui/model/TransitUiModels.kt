package com.nothingmaps.core.ui.model

import com.nothingmaps.core.model.TransitMode

/**
 * Tipos `…Ui` del transporte público en el planificador (pestaña «Transporte»): parámetros de
 * `components/composite/routes/Transit*.kt`. Como el resto de `…Ui`, llegan con los textos ya formateados por el VM
 * (hora en la zona de la parada, «3 paradas · 4 min», «A pie · 5 min · 350 m»…); los componentes no formatean.
 * La única excepción es la cuenta atrás «en 4 min», que se recalcula en pantalla (sin red) a partir de
 * [TransitOptionUi.departureEpochMs].
 */

/** Una línea para su chapa (`NLineBadge`) y su icono de modo. */
data class TransitLineUi(
    val name: String,
    val mode: TransitMode,
    val colorArgb: Int? = null,
    val textColorArgb: Int? = null,
)

/** Un eslabón de la cadena «a pie 5 › U6 › a pie 3» de una opción. */
sealed interface TransitChainItemUi {
    /** [minutes] = solo el número («5»): se pinta junto al icono de andar. */
    data class Walk(val minutes: String) : TransitChainItemUi

    data class Ride(val line: TransitLineUi) : TransitChainItemUi
}

/** Una opción de la lista (y la cabecera de su detalle). */
data class TransitOptionUi(
    val id: String,
    /** Duración en partes número/unidad para la tipografía de puntos: `[("1", "h"), ("12", "min")]`. */
    val duration: List<Pair<String, String>>,
    /** La misma duración en una sola cadena («1 h 12 min»): accesibilidad y pestaña. */
    val durationLabel: String,
    /** «14:26 – 14:36», cada hora en la zona de su parada. */
    val timeRange: String,
    val chain: List<TransitChainItemUi>,
    /** «Sale a las 14:26 de Westbahnhof»; null si todo el trayecto es a pie. */
    val departure: String?,
    /** Hora de salida del primer vehículo (o del viaje), para la cuenta atrás en pantalla. */
    val departureEpochMs: Long,
    val departureZoneId: String? = null,
    /** «Sin transbordos», «1 transbordo». */
    val transfers: String,
    /** «650 m a pie»; null si apenas se anda. */
    val walk: String? = null,
    /** Retraso en tiempo real de la primera salida («+3 min»); null = a su hora o sin tiempo real. */
    val delay: String? = null,
    /** Algún vehículo del viaje está cancelado: la opción se enseña tachada y con «Cancelado». */
    val cancelled: Boolean = false,
    /** La empresa ha publicado avisos para algún tramo (se leen en el detalle). */
    val hasAlerts: Boolean = false,
)

/** Trazo de la línea de tiempo del detalle: el color de la línea (null = gris) o punteado (a pie). */
data class TransitRailUi(val colorArgb: Int?, val dotted: Boolean = false) {
    companion object {
        val WALK = TransitRailUi(colorArgb = null, dotted = true)
    }
}

/** Una parada intermedia del desplegable «3 paradas · 4 min». */
data class TransitIntermediateStopUi(val time: String?, val name: String)

/**
 * Una fila de la línea de tiempo vertical del detalle. [above]/[below] son el trazo por encima y por debajo del
 * punto de la fila (null = nada: principio o final del viaje).
 */
sealed interface TransitTimelineRowUi {
    val above: TransitRailUi?
    val below: TransitRailUi?

    /** Origen o destino del viaje («Tu ubicación», «Hlavné námestie»). */
    data class Endpoint(
        val time: String,
        val name: String,
        val destination: Boolean,
        override val above: TransitRailUi?,
        override val below: TransitRailUi?,
    ) : TransitTimelineRowUi

    /** Parada de subida ([line] no nulo: chapa, «hacia …», andén) o de bajada. */
    data class Stop(
        val time: String,
        val name: String,
        val colorArgb: Int?,
        override val above: TransitRailUi?,
        override val below: TransitRailUi?,
        val line: TransitLineUi? = null,
        val toward: String? = null,
        val platform: String? = null,
        /** Hora programada tachada junto a la real si hay retraso («+3 min»). */
        val delay: String? = null,
        val cancelled: Boolean = false,
    ) : TransitTimelineRowUi

    /** El trayecto dentro del vehículo: «3 paradas · 4 min», desplegable con las intermedias, y los avisos. */
    data class Ride(
        val colorArgb: Int?,
        val stopsLabel: String,
        val intermediate: List<TransitIntermediateStopUi>,
        val alerts: List<String>,
        override val above: TransitRailUi?,
        override val below: TransitRailUi?,
    ) : TransitTimelineRowUi

    /** Tramo a pie: «A pie · 5 min · 350 m» (o «Transbordo · …» entre dos vehículos). */
    data class Walk(
        val text: String,
        override val above: TransitRailUi? = TransitRailUi.WALK,
        override val below: TransitRailUi? = TransitRailUi.WALK,
    ) : TransitTimelineRowUi

    /** Transbordo en la misma parada sin andar: «Transbordo · espera 4 min». */
    data class Transfer(
        val text: String,
        override val above: TransitRailUi?,
        override val below: TransitRailUi?,
    ) : TransitTimelineRowUi
}

/** El detalle de una opción: su cabecera y la línea de tiempo. */
data class TransitDetailUi(
    val option: TransitOptionUi,
    val rows: List<TransitTimelineRowUi>,
)

/** En qué está la pestaña de transporte. */
enum class TransitStatus {
    /** Aún no se ha pedido nada (o falta origen/destino). */
    IDLE,
    LOADING,

    /** Sin red o servidor caído: «Reintentar». */
    ERROR,

    /** No hay rutas para este trayecto (o la zona no tiene datos). No es un error. */
    EMPTY,
    READY,
}

/** Todo lo que pinta la hoja del planificador en la pestaña de transporte. */
data class TransitSheetUi(
    val status: TransitStatus = TransitStatus.IDLE,
    val options: List<TransitOptionUi> = emptyList(),
    /** La opción que se dibuja en el mapa mientras se ve la lista (la más rápida). */
    val highlightedId: String? = null,
    /** Hay más salidas que pedir («Más tarde»). */
    val canLoadLater: Boolean = false,
    val loadingLater: Boolean = false,
    /** Falló el último «Más tarde» (la lista se conserva). */
    val laterFailed: Boolean = false,
    /** Opción abierta; null = se ve la lista. */
    val detail: TransitDetailUi? = null,
)
