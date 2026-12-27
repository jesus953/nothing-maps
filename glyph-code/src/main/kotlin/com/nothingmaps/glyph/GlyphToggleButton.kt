package com.nothingmaps.glyph

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Botón de la barra inferior de navegación (brief §9.5), a la izquierda del de silenciar voz.
 *   apagado: disco 44 dp #343434 (g20) + icono #F3F3F3     encendido: disco #D71921 + icono blanco
 * Solo se muestra si `available` (dispositivo con Glyph) y el usuario no lo ha ocultado en Ajustes.
 * Sustituye los Color(…) por NColors del módulo :core-ui cuando lo integres.
 */
@Composable
fun GlyphToggleButton(enabled: Boolean, available: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    if (!available) return
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (enabled) Color(0xFFD71921) else Color(0xFF343434))
            .clickable(role = Role.Switch, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_glyph),
            contentDescription = stringResource(if (enabled) R.string.cd_glyph_on else R.string.cd_glyph_off),
            tint = if (enabled) Color.White else Color(0xFFF3F3F3),
            modifier = Modifier.size(20.dp),
        )
    }
}
