package com.nothingmaps.core.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Radios de esquina de Nothing Maps (brief §7.2–§7.9). Regla general: tarjetas de contenido
 * 18 dp; tarjeta principal de la ficha 20 dp; hojas inferiores 24 dp (solo esquinas superiores);
 * chips 6 dp; píldoras y botones = altura/2 (píldora completa).
 */
object NShapes {
    /** Tarjeta de contenido genérica (§7.2). */
    val card = RoundedCornerShape(18.dp)

    /** Tarjeta principal de la ficha de lugar (§7.2, maqueta 03). */
    val placeCard = RoundedCornerShape(20.dp)

    /** Hoja inferior (`NSheet`, §7.2): solo esquinas superiores. */
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    /** Chip relleno/contorno (`NChip`, `NTag`, §7.5). */
    val chip = RoundedCornerShape(6.dp)

    /** Píldora (`NPill`, altura 36 → radio 18, §7.5). */
    val pill = RoundedCornerShape(18.dp)

    /** Botón (`NButton`, altura 48 → radio 24, §7.4). */
    val button = RoundedCornerShape(24.dp)

    /** FAB de mapa (§7.4): cuadrado redondeado, no círculo. */
    val fab = RoundedCornerShape(16.dp)

    /** FAB rojo de rutas, 56 dp (§7.4). */
    val fabRoutes = RoundedCornerShape(18.dp)

    /** Botón de icono circular (`NIconButton`, §7.4). */
    val iconButton = CircleShape

    /** Pestaña de modo (`ModeTabs`, §7.5). */
    val modeTab = RoundedCornerShape(16.dp)

    /** Segmentado KM/MI (`NSegmented`, §7.9). */
    val segmented = RoundedCornerShape(8.dp)

    /** Pista del toggle (`NToggle`, altura 26 → radio 13, §7.8). */
    val toggleTrack = RoundedCornerShape(13.dp)
}
