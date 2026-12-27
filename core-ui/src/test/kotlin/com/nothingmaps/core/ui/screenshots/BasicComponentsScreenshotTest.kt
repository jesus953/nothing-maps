package com.nothingmaps.core.ui.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.nothingmaps.core.ui.components.basic.DotoRole
import com.nothingmaps.core.ui.components.basic.DotoText
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NButtonVariant
import com.nothingmaps.core.ui.components.basic.NCard
import com.nothingmaps.core.ui.components.basic.NChip
import com.nothingmaps.core.ui.components.basic.NDataRow
import com.nothingmaps.core.ui.components.basic.NDivider
import com.nothingmaps.core.ui.components.basic.NFab
import com.nothingmaps.core.ui.components.basic.NFabVariant
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.basic.NPill
import com.nothingmaps.core.ui.components.basic.NSectionHeader
import com.nothingmaps.core.ui.components.basic.NSegmented
import com.nothingmaps.core.ui.components.basic.NSheet
import com.nothingmaps.core.ui.components.basic.NSheetState
import com.nothingmaps.core.ui.components.basic.NTag
import com.nothingmaps.core.ui.components.basic.NToggle
import com.nothingmaps.core.ui.components.basic.StatusScrim
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NothingTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captura por componente y estado de `components/basic/` (T1.2, brief §7.1–§7.5, §7.8, §7.9),
 * a `w412dp-h920dp-420dpi` (D-14). Cada `@Test` apila los estados de un componente en un fondo
 * `negro`, salvo los que viven sobre tarjeta (`g11`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "+w412dp-h920dp-420dpi", sdk = [34])
class BasicComponentsScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(
        fileName: String,
        background: androidx.compose.ui.graphics.Color = NColors.negro,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            NothingTheme {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .background(background)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    content()
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$fileName")
    }

    @Test
    fun nCard() = capture("n_card.png") {
        NCard { Row(Modifier.padding(20.dp)) { NToggle(checked = true, onCheckedChange = {}) } }
    }

    @Test
    fun nSheet() = capture("n_sheet.png") {
        NSheet(state = NSheetState.COLLAPSED, collapsedHeight = 90.dp) {}
        NSheet(state = NSheetState.MEDIUM, mediumHeight = 160.dp) {}
        NSheet(state = NSheetState.EXPANDED, expandedHeight = 220.dp) {}
    }

    @Test
    fun nDivider() = capture("n_divider.png", background = NColors.g11) {
        NDivider()
        NDivider(startIndent = 54.dp)
    }

    @Test
    fun nDataRow() = capture("n_data_row.png", background = NColors.g11) {
        NDataRow(icon = NIcons.reloj, title = "Abierto", subtitle = "Cierra a las 20:00")
        NDataRow(icon = NIcons.monte, title = "Altitud 104 m", subtitle = "Mirador a 150 m", value = "1,2 km")
        NDataRow(title = "Cuesta del Castillo, s/n, Villamar")
    }

    @Test
    fun nButton() = capture("n_button.png") {
        NButton(text = "Cómo llegar", onClick = {}, icon = NIcons.navegar)
        NButton(text = "Iniciar", onClick = {}, variant = NButtonVariant.SECONDARY, icon = NIcons.navegar)
        NButton(text = "Guardar", onClick = {}, variant = NButtonVariant.LIGHT, icon = NIcons.estrella)
        NButton(text = "Cómo llegar", onClick = {}, enabled = false)
    }

    @Test
    fun nIconButton() = capture("n_icon_button.png") {
        NIconButton(icon = NIcons.compartir, contentDescription = "Compartir", onClick = {})
        NIconButton(
            icon = NIcons.brujula,
            contentDescription = "Brújula",
            onClick = {},
            size = 44.dp,
            background = NColors.g20,
        )
    }

    @Test
    fun nFab() = capture("n_fab.png") {
        NFab(icon = NIcons.capas, contentDescription = "Capas", onClick = {})
        NFab(icon = NIcons.ruta, contentDescription = "Rutas", onClick = {}, variant = NFabVariant.ROUTES)
    }

    @Test
    fun nPill() = capture("n_pill.png") {
        NPill(text = "Cafeterías", onClick = {}, icon = NIcons.mas)
        NPill(text = "Casa", onClick = {}, icon = NIcons.casa, trailing = "7 min")
        NPill(text = "Coche", onClick = {}, selected = true)
    }

    @Test
    fun nChip() = capture("n_chip.png") {
        NChip(text = "12 MP")
    }

    @Test
    fun nTag() = capture("n_tag.png") {
        NTag(text = "Sendero")
        NTag(text = "Escaleras", icon = NIcons.escaleras)
    }

    @Test
    fun nToggle() = capture("n_toggle.png", background = NColors.g11) {
        NToggle(checked = true, onCheckedChange = {})
        NToggle(checked = false, onCheckedChange = {})
    }

    @Test
    fun nSegmented() = capture("n_segmented.png", background = NColors.g11) {
        NSegmented(options = listOf("KM", "MI"), selected = "KM", onSelected = {}, labelOf = { it })
        NSegmented(options = listOf("KM", "MI"), selected = "MI", onSelected = {}, labelOf = { it })
    }

    @Test
    fun nSectionHeader() = capture("n_section_header.png") {
        NSectionHeader(title = "Accesos rápidos")
        NSectionHeader(title = "Accesos rápidos", action = "Editar", onActionClick = {})
    }

    @Test
    fun dotoText() = capture("doto_text.png") {
        DotoText("24", DotoRole.DISPLAY)
        DotoText("130", DotoRole.BIG)
        DotoText("10:27", DotoRole.MID)
    }

    @Test
    fun statusScrim() = capture("status_scrim.png", background = NColors.g14) {
        StatusScrim()
    }
}
