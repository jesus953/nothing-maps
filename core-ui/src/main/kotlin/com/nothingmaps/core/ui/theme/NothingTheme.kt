package com.nothingmaps.core.ui.theme

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.launch

/**
 * Tema único de Nothing Maps (brief §3–§4, D-16). No hay modo claro: la app es solo oscura y
 * el `colorScheme` de M3 se sobrescribe entero con [NColors] (nunca se usan los valores por
 * defecto de Material). Sin elevación Material (tonalElevation en 0 en todo el colorScheme) y sin
 * ripple de color: [LocalIndication] oscurece con un negro plano al 16 %, igual sobre cualquier
 * color de fondo (§3.3 «sombras solo rgba(0,0,0,.55), sin elevación Material por defecto»).
 */
@Composable
fun NothingTheme(
    fonts: NFontFamilies = NFontFamilies.Bundled,
    content: @Composable () -> Unit,
) {
    val typography = remember(fonts) { nTypography(fonts) }
    val colorScheme = remember {
        darkColorScheme(
            primary = NColors.rojo,
            onPrimary = NColors.blanco,
            primaryContainer = NColors.g11,
            onPrimaryContainer = NColors.g95,
            secondary = NColors.amarillo,
            onSecondary = NColors.negro,
            secondaryContainer = NColors.g11,
            onSecondaryContainer = NColors.g95,
            tertiary = NColors.g57,
            onTertiary = NColors.negro,
            background = NColors.negro,
            onBackground = NColors.g95,
            surface = NColors.g11,
            onSurface = NColors.g95,
            surfaceVariant = NColors.g16,
            onSurfaceVariant = NColors.g57,
            outline = NColors.g28,
            outlineVariant = NColors.g20,
            // No hay color de error dedicado (§3.3: el rojo nunca es error); los avisos se pintan
            // en texto g95 con icono `aviso` amarillo, no leyendo este slot de M3.
            error = NColors.amarillo,
            onError = NColors.negro,
            errorContainer = NColors.g20,
            onErrorContainer = NColors.g95,
            scrim = NColors.negro,
        )
    }
    CompositionLocalProvider(
        LocalNFonts provides fonts,
        LocalNTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = Shapes(),
        ) {
            // Dentro del `content` de MaterialTheme: M3 vuelve a poner `ripple()` en su propio
            // CompositionLocalProvider interno, así que proveer NIndication fuera no lo sustituía.
            CompositionLocalProvider(LocalIndication provides NIndication, content = content)
        }
    }
}

/** Objeto de acceso corto, al estilo `MaterialTheme.colorScheme` / `MaterialTheme.typography`. */
object NTheme {
    val colors: NColors get() = NColors

    val typography: NTypography
        @Composable get() = LocalNTypography.current

    val fonts: NFontFamilies
        @Composable get() = LocalNFonts.current
}

/**
 * Indicación sin ripple de color (§3.3): un plano negro al 16 % de opacidad mientras el elemento
 * está presionado, igual sobre gris que sobre rojo o amarillo. Sin animación de expansión ni tinte.
 */
private object NIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = NIndicationNode(interactionSource)

    override fun hashCode(): Int = -1

    override fun equals(other: Any?): Boolean = other === this
}

private class NIndicationNode(private val interactionSource: InteractionSource) :
    Modifier.Node(), DrawModifierNode {
    private var pressed by mutableStateOf(false)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (pressed) {
            drawRect(color = Color.Black.copy(alpha = 0.16f))
        }
    }
}
