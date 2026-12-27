package com.nothingmaps.feature.navigation.ui.steps

import com.nothingmaps.feature.navigation.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.nothingmaps.core.nav.StepsDest
import com.nothingmaps.core.ui.components.basic.NButton
import com.nothingmaps.core.ui.components.basic.NIconButton
import com.nothingmaps.core.ui.components.composite.routes.StepsList
import com.nothingmaps.core.ui.components.composite.routes.SummaryCard
import com.nothingmaps.core.ui.components.viz.RouteLineSample
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.core.ui.theme.NTheme

/** Registra `StepsDest` en el `NavHost` de `:app` (plan §2.6). */
fun NavGraphBuilder.stepsScreen(onBack: () -> Unit, onOpenNavigation: () -> Unit) {
    composable<StepsDest> {
        val viewModel: StepsViewModel = hiltViewModel()
        val state by viewModel.uiState.collectAsState()
        val context = LocalContext.current
        LaunchedEffect(viewModel) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    StepsEffect.Back -> onBack()
                    StepsEffect.OpenNavigation -> onOpenNavigation()
                    is StepsEffect.ShareText -> {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, effect.text)
                        }
                        context.startActivity(Intent.createChooser(send, null))
                    }
                }
            }
        }
        StepsScreen(state = state, onEvent = viewModel::onEvent)
    }
}

/**
 * Indicaciones (T6.4, brief §9.7, maqueta 09): cabecera (`atras` + título + subtítulo +
 * [RouteLineSample]), [SummaryCard], [StepsList] y, al pie, un degradado negro de 150 dp con
 * «Iniciar» (oculto si ya se navega, [StepsUiState.canStart]) y el botón de compartir.
 */
@Composable
fun StepsScreen(state: StepsUiState, onEvent: (StepsEvent) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(NColors.negro)) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 150.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NIconButton(icon = NIcons.atras, contentDescription = stringResource(com.nothingmaps.core.ui.R.string.cd_back), onClick = { onEvent(StepsEvent.Back) })
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(text = state.title, style = NTheme.typography.subtitle, color = NColors.g95)
                    Text(text = state.subtitle, style = NTheme.typography.body2)
                }
                RouteLineSample(mode = state.mode)
            }
            SummaryCard(items = state.summary, modifier = Modifier.padding(horizontal = 16.dp))
            StepsList(steps = state.steps, modifier = Modifier.padding(top = 16.dp))
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.verticalGradient(listOf(NColors.negro.copy(alpha = 0f), NColors.negro)))
                .padding(16.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.canStart) {
                    NButton(
                        text = stringResource(R.string.action_iniciar),
                        onClick = { onEvent(StepsEvent.Start) },
                        icon = NIcons.navegar,
                        modifier = Modifier.weight(1f),
                    )
                }
                NIconButton(
                    icon = NIcons.compartir,
                    contentDescription = stringResource(R.string.cd_share),
                    onClick = { onEvent(StepsEvent.Share) },
                    size = 56.dp,
                    background = NColors.g20,
                )
            }
        }
    }
}
