package com.nothingmaps.feature.search.search

import com.nothingmaps.core.nav.SearchPurpose

/** Buscar (brief §9.2), recortado: sin recientes ni categorías hoy. Guardados y marcadores propios arriba (G.9). */
data class SearchUiState(
    val query: String = "",
    val purpose: SearchPurpose = SearchPurpose.DESTINO,
    val suggestions: List<SuggestionUi> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** Buscar se abrió desde el micro de Explorar: empieza escuchando y sin teclado. */
    val voiceOnOpen: Boolean = false,
    /** Tras buscar por voz: la opción más indicada y la cuenta atrás para ir sola a ella (null = sin cuenta atrás). */
    val autoPick: AutoPickUi? = null,
    /** Ajuste «Reconocer la voz con Google». */
    val voiceOnline: Boolean = false,
)

/** Fila [placeId] marcada con la barra roja que se vacía en [durationMs]. */
data class AutoPickUi(val placeId: String, val durationMs: Long)

data class SuggestionUi(
    val placeId: String,
    val title: String,
    val match: List<IntRange>,
    val subtitle: String?,
    val distance: String?,
    val icon: Int,
    val iconTint: androidx.compose.ui.graphics.Color,
    /** De dónde sale la fila: guardados y marcadores van primero (máx. 3), luego Photon sin duplicados (G.9). */
    val kind: SuggestionKind = SuggestionKind.REMOTO,
    /** Distancia en metros (la de [distance] sin formatear): desempata la opción más indicada de la voz. */
    val distanceM: Double? = null,
)

enum class SuggestionKind { GUARDADO, MARCADOR, REMOTO }

sealed interface SearchEvent {
    data class QueryChanged(val q: String) : SearchEvent
    data object Back : SearchEvent
    data class SuggestionClicked(val placeId: String) : SearchEvent
    /** Lo dicho por voz (hoja «Escuchando» o ventana del sistema). */
    data class VoiceResult(val text: String) : SearchEvent
    /** La hoja se quedó sin oír nada: la voz pide que se repita. */
    data object VoiceNotHeard : SearchEvent
}

sealed interface SearchEffect {
    data class OpenPlanner(val dest: com.nothingmaps.core.nav.PlannerDest) : SearchEffect
    data class ReturnPicked(val placeId: String) : SearchEffect
    data object Close : SearchEffect
}
