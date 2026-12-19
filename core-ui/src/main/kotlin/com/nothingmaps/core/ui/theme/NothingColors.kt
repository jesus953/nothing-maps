package com.nothingmaps.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Paleta cerrada de Nothing Maps (brief §3). Estos son los ÚNICOS 16 colores permitidos en toda
 * la app (UI + mapa): no añadas ninguno más aquí ni lo construyas en ningún otro fichero.
 *
 * Este es el ÚNICO fichero del repositorio (fuera de `glyph-code/`, ya escrito) donde puede
 * aparecer `Color(0x…)`: lo vigila `PaletteGuardTest`.
 */
object NColors {
    // Rampa de grises (§3.1), nombrados por su luminosidad aproximada.
    val negro = Color(0xFF000000)
    val g09 = Color(0xFF181818)
    val g11 = Color(0xFF1C1C1C)
    val g14 = Color(0xFF232323)
    val g16 = Color(0xFF2A2A2A)
    val g20 = Color(0xFF343434)
    val g25 = Color(0xFF404040)
    val g28 = Color(0xFF484848)
    val g36 = Color(0xFF5C5C5C)
    val g48 = Color(0xFF7A7A7A)
    val g57 = Color(0xFF929292)
    val g79 = Color(0xFFC9C9C9)
    val g95 = Color(0xFFF3F3F3)
    val blanco = Color(0xFFFFFFFF)

    // Acentos (§3.2). [rojo] es el acento del estilo elegido en Ajustes: Nothing (#D71921) o Essential (#FCC700).
    // Es estado de Compose: al cambiarlo, lo que lo lee se recompone (la app además recrea la Activity).
    val rojoNothing = Color(0xFFD71921)
    val acentoEssential = Color(0xFFFCC700)
    private val acento = androidx.compose.runtime.mutableStateOf(rojoNothing)
    val rojo: Color get() = acento.value

    /** Estilo «Essential» (todo lo rojo pasa a #FCC700) o Nothing (rojo de serie). */
    fun usarEssential(essential: Boolean) {
        acento.value = if (essential) acentoEssential else rojoNothing
    }
    val amarillo = Color(0xFFFFC700)
}
