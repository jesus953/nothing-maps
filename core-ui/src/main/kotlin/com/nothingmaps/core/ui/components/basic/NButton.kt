package com.nothingmaps.core.ui.components.basic

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/** Variantes de `NButton` (brief §7.4). */
enum class NButtonVariant { PRIMARY, SECONDARY, LIGHT }

/**
 * Botón (brief §7.4): altura 48 dp, radio 24 dp, icono opcional 20 dp con gap 8 a la izquierda del
 * texto. `PRIMARY` (fondo rojo, «Cómo llegar», «Iniciar»), `SECONDARY` (borde `g28`), `LIGHT`
 * (invertido, fondo `g95`, texto negro — solo para «seleccionado»).
 */
@Composable
fun NButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: NButtonVariant = NButtonVariant.PRIMARY,
    icon: Int? = null,
    enabled: Boolean = true,
    iconTint: Color? = null,
) {
    val background = when (variant) {
        NButtonVariant.PRIMARY -> NColors.rojo
        NButtonVariant.SECONDARY -> Color.Transparent
        NButtonVariant.LIGHT -> NColors.g95
    }
    val content = when (variant) {
        NButtonVariant.PRIMARY -> NColors.blanco
        NButtonVariant.SECONDARY -> NColors.g95
        NButtonVariant.LIGHT -> NColors.negro
    }
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.4f)
            .height(48.dp)
            .clip(NShapes.button)
            .background(background, NShapes.button)
            .then(
                if (variant == NButtonVariant.SECONDARY) {
                    Modifier.border(1.dp, NColors.g28, NShapes.button)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = iconTint ?: content,
                modifier = Modifier.height(20.dp),
            )
        }
        Text(
            text = text,
            style = NTheme.typography.body.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp),
            color = content,
        )
    }
}

@Preview(name = "NButton — Primary", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NButtonPrimaryPreview() {
    NothingTheme { NButton(text = "Cómo llegar", onClick = {}, icon = NIcons.navegar) }
}

@Preview(name = "NButton — Secondary", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NButtonSecondaryPreview() {
    NothingTheme { NButton(text = "Iniciar", onClick = {}, variant = NButtonVariant.SECONDARY, icon = NIcons.navegar) }
}

@Preview(name = "NButton — Light", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NButtonLightPreview() {
    NothingTheme { NButton(text = "Guardar", onClick = {}, variant = NButtonVariant.LIGHT, icon = NIcons.estrella) }
}

@Preview(name = "NButton — deshabilitado", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NButtonDisabledPreview() {
    NothingTheme { NButton(text = "Cómo llegar", onClick = {}, enabled = false) }
}
