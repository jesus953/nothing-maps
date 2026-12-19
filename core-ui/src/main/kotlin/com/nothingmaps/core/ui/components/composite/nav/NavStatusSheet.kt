package com.nothingmaps.core.ui.components.composite.nav

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NTheme
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Hoja de estado de navegación (brief §9.5/§9.6, maquetas 07/08): a diferencia de [com.nothingmaps.core.ui.components.basic.NSheet]
 * no se arrastra, siempre está anclada al fondo. Botón `cerrar` 44 dp `g20` a la izquierda; al centro la
 * hora de llegada en Doto 36 ([DotoRole.MID]) junto a la etiqueta «LLEGADA», y debajo el resumen
 * («2 min · 900 m») en mono 12 `g79`. A la derecha, los slots de Glyph (§11) y voz (F8): el brief los
 * pide ya en el sitio pero **ocultos hoy** (`showGlyphButton`/`showVoiceButton` en `false` por
 * defecto) porque ni el guiado por Glyph ni el TTS se implementan en esta tarea.
 *
 * El fondo llega hasta abajo por detrás de la barra de gestos; el contenido queda por encima (`navigationBarsPadding`).
 * [onArrivalLongClick]: pulsación larga en la hora de llegada, solo para los mandos de depuración (`null` = nada).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NavStatusSheet(
    arrivalTime: String,
    summary: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    showGlyphButton: Boolean = false,
    glyphActive: Boolean = false,
    onGlyphClick: () -> Unit = {},
    showVoiceButton: Boolean = false,
    voiceMuted: Boolean = false,
    onVoiceClick: () -> Unit = {},
    onArrivalLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(NShapes.sheet)
            .background(NColors.g11, NShapes.sheet)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NIconButton(
            icon = NIcons.cerrar,
            contentDescription = stringResource(R.string.cd_close),
            onClick = onClose,
            size = 44.dp,
            background = NColors.g20,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .then(
                    if (onArrivalLongClick != null) {
                        Modifier.combinedClickable(onClick = {}, onLongClick = onArrivalLongClick)
                    } else {
                        Modifier
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                DotoText(text = arrivalTime, role = DotoRole.MID)
                Text(
                    text = stringResource(R.string.section_llegada).uppercase(),
                    style = NTheme.typography.section,
                    color = NColors.g57,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
            }
            Text(
                text = summary,
                style = NTheme.typography.mono.copy(fontSize = 12.sp),
                color = NColors.g79,
            )
        }
        if (showGlyphButton || showVoiceButton) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showGlyphButton) {
                    NIconButton(
                        icon = NIcons.glyph,
                        contentDescription = stringResource(R.string.cd_glyph_toggle),
                        onClick = onGlyphClick,
                        size = 44.dp,
                        background = if (glyphActive) NColors.rojo else NColors.g20,
                        tint = if (glyphActive) NColors.blanco else NColors.g95,
                    )
                }
                if (showVoiceButton) {
                    NIconButton(
                        icon = NIcons.altavoz,
                        contentDescription = stringResource(R.string.cd_voice_toggle),
                        onClick = onVoiceClick,
                        size = 44.dp,
                        background = NColors.g20,
                        tint = if (voiceMuted) NColors.g57 else NColors.g95,
                    )
                }
            }
        }
    }
}

@Preview(name = "NavStatusSheet — hoy (sin glyph/voz)", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NavStatusSheetPreview() {
    NothingTheme { NavStatusSheet(arrivalTime = "10:27", summary = "2 min · 900 m", onClose = {}) }
}

@Preview(name = "NavStatusSheet — con slots de Glyph y voz", widthDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NavStatusSheetWithSlotsPreview() {
    NothingTheme {
        NavStatusSheet(
            arrivalTime = "10:27",
            summary = "2 min · 900 m",
            onClose = {},
            showGlyphButton = true,
            showVoiceButton = true,
        )
    }
}
