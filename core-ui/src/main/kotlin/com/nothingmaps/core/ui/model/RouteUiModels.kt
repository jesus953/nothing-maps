package com.nothingmaps.core.ui.model

import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.TravelMode

/**
 * Tipos `…Ui` del planificador (plan §2.7): parámetros de los componentes de
 * `components/composite/routes/`, no del dominio. El VM (`PlannerViewModel`, `StepsViewModel`,
 * fuera de este encargo) ya entrega los textos formateados (`FormatUseCase`); estos componentes no
 * formatean números ni distancias.
 */

/** Celda de [com.nothingmaps.core.ui.components.composite.routes.ModeTabs] (brief §7.5). */
data class ModeTabUi(
    /** Texto ya formateado («3 min»). `null` mientras se calcula → la celda pinta «— min» en g36. */
    val timeLabel: String? = null,
)

/** Cabecera de la hoja del planificador (brief §9.4): minutos en `display-dot` + modo activo. */
data class PlannerHeaderUi(
    val minutes: String,
    val mode: TravelMode,
)

/** Fila de alternativa en coche (brief §9.4): «Alternativa · 4 min · 2,1 km». */
data class AlternativeUi(
    val timeLabel: String,
    val distanceLabel: String,
)

/** Paso de maniobra (brief §9.4 «primeros pasos» y §9.7 `09_pasos`). */
data class StepUi(
    val kind: ManeuverKind,
    val text: String,
    val distanceLabel: String,
)

/** Tag informativo de la ruta a pie (brief §9.4: «SENDERO 490 M», «ESCALERAS», «SOMBRA PARCIAL»). */
data class RouteTagUi(
    val text: String,
    /** Icono opcional de `iconos/ui` (§8); `null` para tags sin icono («SOMBRA PARCIAL»). */
    val icon: Int? = null,
)

/**
 * Bloque de altimetría (brief §7.6, §9.4 bici): perfil de alturas para [DotBar] + 4 stats en
 * `mono-num`. `progressColumn` es la columna actual en navegación (bici, §9.6); `null` en el
 * planificador, donde no hay recorrido que pintar en amarillo.
 */
data class ElevationUi(
    val heights: List<Float>,
    val minLabel: String,
    val maxLabel: String,
    val gainLabel: String,
    val lossLabel: String,
    val maxGradeLabel: String,
    val bikeLaneKmLabel: String,
    val progressColumn: Int? = null,
)
