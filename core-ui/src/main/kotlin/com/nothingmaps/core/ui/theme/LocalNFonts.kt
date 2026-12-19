package com.nothingmaps.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.ui.R
import java.io.File

/**
 * Familias inyectables (D-16): el tema lee las familias de [LocalNFonts] en vez de referenciar los
 * recursos de fuente directamente, para que la pantalla de «fuentes de usuario» (F8) pueda
 * sustituirlas sin tocar ningún componente. Por defecto son las tres incluidas en `res/font/`.
 *
 * Solo tres roles, los del brief §4: `doto` (matriz de puntos, reservada a los tres datos «héroe»),
 * `grotesk` (interfaz general) y `mono` (datos pequeños / etiquetas técnicas, siempre en
 * mayúsculas). Noto Sans no entra aquí: la usa MapLibre para los glifos SDF del mapa, no Compose.
 */
@Immutable
data class NFontFamilies(
    val doto: FontFamily,
    val grotesk: FontFamily,
    val mono: FontFamily,
) {
    companion object {
        /** Fuentes incluidas en el repositorio (brief §4): las que se usan si nadie las cambia. */
        val Bundled: NFontFamilies = NFontFamilies(
            doto = FontFamily(
                Font(
                    resId = R.font.doto,
                    weight = FontWeight.Black,
                    variationSettings = FontVariation.Settings(
                        FontVariation.weight(900),
                        FontVariation.Setting("ROND", 100f),
                    ),
                ),
            ),
            grotesk = FontFamily(
                Font(R.font.space_grotesk_400, weight = FontWeight.Normal),
                Font(R.font.space_grotesk_500, weight = FontWeight.Medium),
                Font(R.font.space_grotesk_600, weight = FontWeight.SemiBold),
                Font(R.font.space_grotesk_700, weight = FontWeight.Bold),
            ),
            mono = FontFamily(
                Font(R.font.space_mono_400, weight = FontWeight.Normal),
                Font(R.font.space_mono_700, weight = FontWeight.Bold),
            ),
        )
    }
}

val LocalNFonts = staticCompositionLocalOf { NFontFamilies.Bundled }

/**
 * Sustituye por rol las familias de [NFontFamilies.Bundled] por las que el usuario eligió en Ajustes
 * §9.9 (G.17, `UserFontsRepository.fontPaths()`): `null` en [paths] para un rol = se queda la de
 * fábrica. El fichero elegido por SAF ya viene validado (`Typeface.createFromFile`, en
 * `AndroidUserFontsRepository`), así que aquí solo se envuelve en un [FontFamily] de una sola
 * variación; se pierden los ejes `wght`/`ROND` de Doto si el usuario sustituye ese rol (no se puede
 * asumir que su fichero los tenga), lo cual es el único caso donde una fuente de usuario no imita
 * el look Ndot exacto — aceptado, ya que el usuario eligió sustituirla a propósito.
 */
fun userNFontFamilies(paths: Map<FontRole, String?>, bundled: NFontFamilies = NFontFamilies.Bundled): NFontFamilies =
    NFontFamilies(
        doto = paths[FontRole.DOT]?.let { FontFamily(Font(File(it))) } ?: bundled.doto,
        grotesk = paths[FontRole.UI]?.let { FontFamily(Font(File(it))) } ?: bundled.grotesk,
        mono = paths[FontRole.MONO]?.let { FontFamily(Font(File(it))) } ?: bundled.mono,
    )
