package com.nothingmaps.core.ui.components.composite.car

import androidx.compose.ui.graphics.Color

/**
 * Colores propios del HUD de la skin «Neon Coast» (id interno `minimap`), copiados del prototipo de la skin
 * (`.card` = rgba(20,20,26,.86)). No son de la interfaz Nothing: la skin pinta su propio mundo y su HUD, así
 * que no entran en la paleta cerrada de [com.nothingmaps.core.ui.theme.NColors].
 *
 * Es el segundo fichero (con NothingColors.kt) que `PaletteGuardTest` deja tener `Color(0x…)`: cualquier color
 * nuevo del HUD de la skin va aquí, no en MinimapNavHud.kt.
 */
internal object MinimapHudColors {
    /** Fondo de las tarjetas del HUD: rgba(20,20,26,.86). */
    val cardBg = Color(0xDB14141A)
    /** Sombra de las tarjetas. */
    val cardShadow = Color(0x59000000)
    /** Agujero del icono de llegada (el mismo tono que la tarjeta, opaco). */
    val glyphHole = Color(0xFF141418)
}
