package com.nothingmaps.feature.settings.settings

import com.nothingmaps.core.model.FontRole

/**
 * Estado de Ajustes (brief §9.9, mínimo de este encargo: cambio del cliente 2026-09-27 §3 —
 * MAPA fijo, NAVEGACIÓN con D-46, TIPOGRAFÍA con G.17, ACERCA DE estático). La pantalla solo pinta
 * esto y emite [SettingsEvent]; toda la persistencia vive en `AppPreferences`/`UserFontsRepository`
 * (`:core-model`), inyectadas en [SettingsViewModel].
 */
data class SettingsUiState(
    val openPlaceSheet: Boolean = true,
    /** «Mostrar negocios en el mapa» (por defecto activado): ver [com.nothingmaps.core.model.AppPreferences.showBusinesses]. */
    val showBusinesses: Boolean = true,
    /** «Radares en el mapa» de Explorar (por defecto apagado): ver [com.nothingmaps.core.model.AppPreferences.showRadars]. */
    val showRadars: Boolean = false,
    /** «Indicaciones por voz» y «Frases y avisos de Hera» (por defecto activados). */
    val voiceGuidance: Boolean = true,
    val heraPhrases: Boolean = true,
    /** «Ir directo al buscar por voz» (por defecto activado). */
    val voiceAutoGo: Boolean = true,
    /** «Reconocer la voz con Google» (por defecto apagado: sin datos). */
    val voiceOnline: Boolean = false,
    /** Estilo «Essential» (acento #FCC700) en lugar de Nothing. */
    val essentialStyle: Boolean = false,
    /** Mapa → «Skin del mapa»: "nothing" o "minimap" (Neon Coast). */
    val mapSkin: String = "nothing",
    /** Android Auto → «Voz en el coche» (por defecto todo). */
    val carVoiceMode: com.nothingmaps.core.model.CarVoiceMode = com.nothingmaps.core.model.CarVoiceMode.TODO,
    val fonts: Map<FontRole, FontRowUi> = emptyMap(),
    val loading: Boolean = true,
)

/** Fila de un rol de fuente (G.17): [fileName] es el fichero copiado a `filesDir/fonts/` cuando
 *  [isCustom]; `null` = fuente de fábrica del brief §4. [error] se pone tras un
 *  [com.nothingmaps.core.model.FontImportResult.Error] y lo limpia [SettingsEvent.FontErrorDismissed]. */
data class FontRowUi(
    val role: FontRole,
    val isCustom: Boolean = false,
    val fileName: String? = null,
    val error: Boolean = false,
)

sealed interface SettingsEvent {
    data class OpenPlaceSheetToggled(val enabled: Boolean) : SettingsEvent
    data class ShowBusinessesToggled(val enabled: Boolean) : SettingsEvent
    data class ShowRadarsToggled(val enabled: Boolean) : SettingsEvent
    data class VoiceGuidanceToggled(val enabled: Boolean) : SettingsEvent
    data class HeraPhrasesToggled(val enabled: Boolean) : SettingsEvent
    data class VoiceAutoGoToggled(val enabled: Boolean) : SettingsEvent
    data class VoiceOnlineToggled(val enabled: Boolean) : SettingsEvent
    /** Toque en «Estilo»: alterna Nothing ↔ Essential. */
    data object StyleClicked : SettingsEvent
    data class CarVoiceModeChosen(val mode: com.nothingmaps.core.model.CarVoiceMode) : SettingsEvent
    data class MapSkinChosen(val id: String) : SettingsEvent
    /** [uri] es el `content://…` que devuelve el selector SAF (`ActivityResultContracts.OpenDocument`),
     *  ya como `String` (el contrato de [com.nothingmaps.core.model.UserFontsRepository] es puro Kotlin). */
    data class FontPicked(val role: FontRole, val uri: String) : SettingsEvent
    data class FontReset(val role: FontRole) : SettingsEvent
    data class FontErrorDismissed(val role: FontRole) : SettingsEvent
    data object Back : SettingsEvent
}

sealed interface SettingsEffect {
    data object Close : SettingsEffect
}
