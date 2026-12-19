package com.nothingmaps.core.ui.components.saved

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.model.SaveListRowUi
import com.nothingmaps.core.ui.model.SaveTargetsUi
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Hoja «Guardar en» (plan §4, abierta desde «CAMBIAR» de la estrella): Casa, Trabajo, Favoritos,
 * Quiero ir y las listas propias, cada una con su marca de seleccionado (§3.3: se invierte, disco
 * `g95` relleno en vez de un icono de check que no está en §8), «+ Nueva lista» y «Guardar».
 */
@Composable
fun SaveToListSheet(
    target: SaveTargetsUi,
    onToggleHome: () -> Unit,
    onToggleWork: () -> Unit,
    onToggleList: (Long) -> Unit,
    onNewList: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        CheckRow(
            icon = NIcons.casa,
            name = stringResource(R.string.saved_home),
            checked = target.homeChecked,
            onClick = onToggleHome,
        )
        NDivider(startIndent = 54.dp)
        CheckRow(
            icon = NIcons.marcador,
            name = stringResource(R.string.saved_work),
            checked = target.workChecked,
            onClick = onToggleWork,
        )
        target.lists.forEach { list ->
            NDivider(startIndent = 54.dp)
            CheckRow(icon = null, name = list.name, checked = list.checked, onClick = { onToggleList(list.id) })
        }
        NDivider(startIndent = 54.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clickable(onClick = onNewList)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painter = painterResource(NIcons.mas), contentDescription = null, tint = NColors.g95, modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.saved_new_list),
                style = NTheme.typography.body,
                color = NColors.g95,
                modifier = Modifier.padding(start = 14.dp),
            )
        }
        NButton(
            text = stringResource(R.string.saved_save),
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun CheckRow(icon: Int?, name: String, checked: Boolean, onClick: () -> Unit) {
    val checkedDescription = stringResource(if (checked) R.string.cd_checked else R.string.cd_not_checked)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "$name, $checkedDescription" }
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painter = painterResource(icon), contentDescription = null, tint = NColors.g95, modifier = Modifier.size(20.dp))
        }
        Text(
            text = name,
            style = NTheme.typography.body,
            color = NColors.g95,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = if (icon != null) 14.dp else 0.dp),
        )
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) NColors.g95 else Color.Transparent, CircleShape)
                .border(1.dp, if (checked) NColors.g95 else NColors.g28, CircleShape),
        )
    }
}

@Preview(name = "SaveToListSheet", widthDp = 412, showBackground = true, backgroundColor = 0xFF1C1C1C)
@Composable
private fun SaveToListSheetPreview() {
    NothingTheme {
        SaveToListSheet(
            target = SaveTargetsUi(
                lists = listOf(
                    SaveListRowUi(id = 1, name = "Favoritos", checked = true),
                    SaveListRowUi(id = 2, name = "Quiero ir", checked = false),
                    SaveListRowUi(id = 3, name = "Ruta de verano", checked = false),
                ),
                homeChecked = false,
                workChecked = false,
            ),
            onToggleHome = {},
            onToggleWork = {},
            onToggleList = {},
            onNewList = {},
            onConfirm = {},
        )
    }
}
