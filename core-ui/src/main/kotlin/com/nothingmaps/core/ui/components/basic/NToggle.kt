package com.nothingmaps.core.ui.components.basic

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Toggle (brief §7.8): pista 44×26 dp, radio 13. ON: fondo rojo, botón blanco 20 dp a la derecha.
 * OFF: fondo `g20`, botón `g57` a la izquierda. Sin animación de color intermedia (corte seco);
 * solo el desplazamiento del botón se anima, 120 ms.
 */
@Composable
fun NToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackColor = if (checked) NColors.rojo else NColors.g20
    val thumbColor = if (checked) NColors.blanco else NColors.g57
    val interactionSource = remember { MutableInteractionSource() }
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(durationMillis = 120),
        label = "toggle-thumb",
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(NShapes.toggleTrack)
            .background(trackColor, NShapes.toggleTrack)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = { onCheckedChange(!checked) },
            )
            .semantics {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            },
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(thumbColor, CircleShape),
        )
    }
}

@Preview(name = "NToggle — ON", showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NTogglePreviewOn() {
    NothingTheme { NToggle(checked = true, onCheckedChange = {}) }
}

@Preview(name = "NToggle — OFF", showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun NTogglePreviewOff() {
    NothingTheme { NToggle(checked = false, onCheckedChange = {}) }
}
