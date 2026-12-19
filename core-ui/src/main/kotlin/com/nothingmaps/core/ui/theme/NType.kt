package com.nothingmaps.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Escala tipográfica de Nothing Maps (brief §4), construida sobre las familias inyectables de
 * [NFontFamilies] (D-16). Los tres primeros estilos (`displayDot`, `bigDot`, `midDot`) son la
 * matriz de puntos Doto y se reservan a los tres datos «héroe» del brief: minutos de ruta en la
 * hoja, distancia a la maniobra en navegación, hora de llegada. No uses Doto en ningún otro sitio.
 *
 * Los estilos no fijan color salvo donde el brief lo pide explícitamente (`body2`, `section`): el
 * resto lo decide quien pinta el texto.
 */
@Immutable
data class NTypography(
    /** 56sp Doto 900 ROND100. Minutos de la ruta en la hoja (04–06). */
    val displayDot: TextStyle,
    /** 52sp Doto 900 ROND100. Distancia a la maniobra en navegación (07–08). */
    val bigDot: TextStyle,
    /** 36sp Doto 900 ROND100. Hora de llegada en navegación. */
    val midDot: TextStyle,
    /** 30sp Space Grotesk 600, -0.02em. Minutos en accesos rápidos (01). */
    val numBig: TextStyle,
    /** 22sp Space Grotesk 600. Resumen de pasos (09), velocímetro (07). */
    val num: TextStyle,
    /** 16sp Space Mono 400. Stats de altimetría (06). */
    val monoNum: TextStyle,
    /** 22sp Space Grotesk 500, -0.01em. */
    val title: TextStyle,
    /** 17sp Space Grotesk 500. */
    val subtitle: TextStyle,
    /** 15sp Space Grotesk 400. */
    val body: TextStyle,
    /** 13.5sp Space Grotesk 400, color g57. */
    val body2: TextStyle,
    /** 14sp Space Mono 400, +0.02em. Filas de datos de la ficha. MAYÚSCULAS con `.uppercase()`. */
    val mono: TextStyle,
    /** 11.5sp Space Mono 400, +0.03em. Chips y distancias en listas. MAYÚSCULAS con `.uppercase()`. */
    val monoSmall: TextStyle,
    /** 11sp Space Mono 400, +0.10em, color g57. Cabeceras «ACCESOS RÁPIDOS». MAYÚSCULAS con `.uppercase()`. */
    val section: TextStyle,
)

fun nTypography(fonts: NFontFamilies): NTypography = NTypography(
    displayDot = TextStyle(
        fontFamily = fonts.doto,
        fontWeight = FontWeight.Black,
        fontSize = 56.sp,
        lineHeight = 50.4.sp,
        letterSpacing = 0.01.em,
    ),
    bigDot = TextStyle(
        fontFamily = fonts.doto,
        fontWeight = FontWeight.Black,
        fontSize = 52.sp,
        lineHeight = 46.8.sp,
        letterSpacing = 0.01.em,
    ),
    midDot = TextStyle(
        fontFamily = fonts.doto,
        fontWeight = FontWeight.Black,
        fontSize = 36.sp,
        lineHeight = 32.4.sp,
        letterSpacing = 0.01.em,
    ),
    numBig = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        letterSpacing = (-0.02).em,
    ),
    num = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
    ),
    monoNum = TextStyle(
        fontFamily = fonts.mono,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
    ),
    title = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        letterSpacing = (-0.01).em,
    ),
    subtitle = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
    ),
    body = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
    ),
    body2 = TextStyle(
        fontFamily = fonts.grotesk,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        color = NColors.g57,
    ),
    mono = TextStyle(
        fontFamily = fonts.mono,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        letterSpacing = 0.02.em,
    ),
    monoSmall = TextStyle(
        fontFamily = fonts.mono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        letterSpacing = 0.03.em,
    ),
    section = TextStyle(
        fontFamily = fonts.mono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        letterSpacing = 0.10.em,
        color = NColors.g57,
    ),
)

val LocalNTypography = staticCompositionLocalOf { nTypography(NFontFamilies.Bundled) }
