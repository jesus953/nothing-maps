package com.nothingmaps.core.ui.components.basic

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.R
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NShapes
import com.nothingmaps.core.ui.theme.NothingTheme

/** Estados de arrastre de [NSheet] (brief §7.2): colapsada (solo cabecera), media, expandida. */
enum class NSheetState { COLLAPSED, MEDIUM, EXPANDED }

/**
 * Hoja inferior (brief §7.2): fondo `g11`, esquinas superiores 24 dp, «handle» 36×4 dp `g28`
 * centrado a 10 dp del borde superior, sombra `0 -8dp 30dp rgba(0,0,0,.75)`. El arrastre real con
 * `BottomSheetScaffold` lo monta cada pantalla; aquí se representan los tres estados por altura.
 */
@Composable
fun NSheet(
    modifier: Modifier = Modifier,
    state: NSheetState = NSheetState.MEDIUM,
    collapsedHeight: Dp = 120.dp,
    mediumHeight: Dp = 420.dp,
    expandedHeight: Dp = 760.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val height by animateDpAsState(
        targetValue = when (state) {
            NSheetState.COLLAPSED -> collapsedHeight
            NSheetState.MEDIUM -> mediumHeight
            NSheetState.EXPANDED -> expandedHeight
        },
        label = "n-sheet-height",
    )
    val handleDescription = stringResource(R.string.cd_sheet_handle)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .nDropShadow(
                shape = NShapes.sheet,
                blur = 30.dp,
                offsetY = (-8).dp,
                color = Color.Black.copy(alpha = 0.75f),
            )
            .clip(NShapes.sheet)
            .background(NColors.g11, NShapes.sheet),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .semantics { contentDescription = handleDescription },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NColors.g28),
            )
        }
        Column(modifier = Modifier.weight(1f), content = content)
    }
}

@Preview(name = "NSheet — colapsada", widthDp = 380, heightDp = 200, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSheetCollapsedPreview() {
    NothingTheme { NSheet(state = NSheetState.COLLAPSED) {} }
}

@Preview(name = "NSheet — media", widthDp = 380, heightDp = 460, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSheetMediumPreview() {
    NothingTheme { NSheet(state = NSheetState.MEDIUM) {} }
}

@Preview(name = "NSheet — expandida", widthDp = 380, heightDp = 800, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NSheetExpandedPreview() {
    NothingTheme { NSheet(state = NSheetState.EXPANDED) {} }
}
