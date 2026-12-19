package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Editor de un marcador propio (plan §4 «Poner marcador»): rejilla de 20 iconos ([MarkerIconGrid]),
 * campo «Nombre (opcional)» con cursor rojo (mismo patrón que `NSearchBar`: no hay un `NTextField`
 * en §7, así que se usa `BasicTextField` directamente, igual que el buscador), y «Guardar»
 * primario + «Cancelar» secundario. PUNTO va preseleccionado por quien arma el estado (no aquí): un
 * toque en «Guardar» basta sin tocar la rejilla.
 */
@Composable
fun MarkerEditor(
    selectedIcon: MarkerIcon,
    onIconSelected: (MarkerIcon) -> Unit,
    name: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    saving: Boolean = false,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        MarkerIconGrid(selected = selectedIcon, onSelect = onIconSelected, modifier = Modifier.padding(horizontal = 16.dp))
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .fillMaxWidth()
                .height(48.dp)
                .clip(NShapes.button)
                .background(NColors.negro, NShapes.button)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val focusRequester = remember { FocusRequester() }
            androidx.compose.foundation.layout.Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (name.isEmpty()) {
                    androidx.compose.material3.Text(
                        text = stringResource(R.string.saved_name_optional),
                        style = NTheme.typography.body,
                        color = NColors.g57,
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { onNameChange(it.take(MAX_NAME_LENGTH)) },
                    textStyle = NTheme.typography.body.copy(color = NColors.g95),
                    singleLine = true,
                    cursorBrush = SolidColor(NColors.rojo),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NButton(
                text = stringResource(R.string.saved_cancel),
                onClick = onCancel,
                variant = NButtonVariant.SECONDARY,
                modifier = Modifier.weight(1f),
            )
            NButton(
                text = stringResource(R.string.saved_save),
                onClick = onSave,
                enabled = !saving,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private const val MAX_NAME_LENGTH = 40

@Preview(name = "MarkerEditor — vacío", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerEditorEmptyPreview() {
    NothingTheme {
        MarkerEditor(
            selectedIcon = MarkerIcon.PUNTO,
            onIconSelected = {},
            name = "",
            onNameChange = {},
            onSave = {},
            onCancel = {},
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

@Preview(name = "MarkerEditor — con nombre", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun MarkerEditorNamedPreview() {
    NothingTheme {
        MarkerEditor(
            selectedIcon = MarkerIcon.CORAZON,
            onIconSelected = {},
            name = "Casa de Juan",
            onNameChange = {},
            onSave = {},
            onCancel = {},
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}
