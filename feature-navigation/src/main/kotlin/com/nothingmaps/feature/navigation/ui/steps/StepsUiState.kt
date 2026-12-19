package com.nothingmaps.feature.navigation.ui.steps

import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.ui.model.StepUi

/** `StepsUiState`/`StepsEvent` (plan §2.7, brief §9.7, T6.4). */
data class StepsUiState(
    val title: String = "",
    val subtitle: String = "",
    val mode: TravelMode = TravelMode.COCHE,
    val summary: List<Pair<String, String>> = emptyList(),
    val steps: List<StepUi> = emptyList(),
    val canStart: Boolean = true,
)

sealed interface StepsEvent {
    data object Back : StepsEvent
    data object Start : StepsEvent
    data object Share : StepsEvent
}

/** No está en el plan: efecto de un solo disparo para «Iniciar» (abre NavigationDest) y «Compartir». */
sealed interface StepsEffect {
    data object OpenNavigation : StepsEffect
    data class ShareText(val text: String) : StepsEffect
    data object Back : StepsEffect
}
