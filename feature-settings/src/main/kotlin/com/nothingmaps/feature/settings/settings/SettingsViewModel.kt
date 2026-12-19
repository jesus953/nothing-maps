package com.nothingmaps.feature.settings.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontImportResult
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.UserFontsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Ajustes (G.17 parte de UI + D-46). Solo persiste a través de [AppPreferences] y
 * [UserFontsRepository] (`:core-model`, ya implementados por `datos`/`integrador` en `:app`): este
 * VM no toca ficheros ni red directamente, delega en [UserFontsRepository.importFont] la copia a
 * `filesDir/fonts/` y la validación (`Typeface.createFromFile`).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: AppPreferences,
    private val userFonts: UserFontsRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val effectChannel = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = effectChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            prefs.voiceOnline.collect { _state.value = _state.value.copy(voiceOnline = it) }
        }
        viewModelScope.launch {
            prefs.essentialStyle.collect { _state.value = _state.value.copy(essentialStyle = it) }
        }
        viewModelScope.launch {
            prefs.carVoiceMode.collect { _state.value = _state.value.copy(carVoiceMode = it) }
        }
        viewModelScope.launch {
            prefs.mapSkin.collect { _state.value = _state.value.copy(mapSkin = it) }
        }
        viewModelScope.launch {
            combine(prefs.voiceGuidance, prefs.heraPhrases, prefs.voiceAutoGo) { guidance, hera, autoGo -> Triple(guidance, hera, autoGo) }
                .collect { (guidance, hera, autoGo) ->
                    _state.value = _state.value.copy(voiceGuidance = guidance, heraPhrases = hera, voiceAutoGo = autoGo)
                }
        }
        viewModelScope.launch {
            combine(prefs.openPlaceSheet, prefs.showBusinesses, prefs.showRadars, userFonts.fontPaths()) { open, businesses, radars, paths ->
                SettingsPrefs(open, businesses, radars, paths)
            }
                .collect { (open, businesses, radars, paths) ->
                    _state.value = _state.value.copy(
                        openPlaceSheet = open,
                        showBusinesses = businesses,
                        showRadars = radars,
                        fonts = FontRole.entries.associateWith { role ->
                            val path = paths[role]
                            val previousError = _state.value.fonts[role]?.error == true && path == null
                            FontRowUi(
                                role = role,
                                isCustom = path != null,
                                fileName = path?.let { File(it).name },
                                // Un fallo de importación no toca lo ya guardado (§ contrato de
                                // UserFontsRepository): si sigue sin ruta custom se conserva el aviso
                                // hasta que el usuario lo descarte, en vez de perderlo en la siguiente
                                // emisión del flow.
                                error = previousError,
                            )
                        },
                        loading = false,
                    )
                }
        }
    }

    fun onEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.OpenPlaceSheetToggled -> viewModelScope.launch { prefs.setOpenPlaceSheet(event.enabled) }
            is SettingsEvent.ShowBusinessesToggled -> viewModelScope.launch { prefs.setShowBusinesses(event.enabled) }
            is SettingsEvent.ShowRadarsToggled -> viewModelScope.launch { prefs.setShowRadars(event.enabled) }
            is SettingsEvent.VoiceGuidanceToggled -> viewModelScope.launch { prefs.setVoiceGuidance(event.enabled) }
            is SettingsEvent.HeraPhrasesToggled -> viewModelScope.launch { prefs.setHeraPhrases(event.enabled) }
            is SettingsEvent.VoiceAutoGoToggled -> viewModelScope.launch { prefs.setVoiceAutoGo(event.enabled) }
            is SettingsEvent.VoiceOnlineToggled -> viewModelScope.launch { prefs.setVoiceOnline(event.enabled) }
            SettingsEvent.StyleClicked -> viewModelScope.launch { prefs.setEssentialStyle(!_state.value.essentialStyle) }
            is SettingsEvent.CarVoiceModeChosen -> viewModelScope.launch { prefs.setCarVoiceMode(event.mode) }
            is SettingsEvent.MapSkinChosen -> viewModelScope.launch { prefs.setMapSkin(event.id) }
            is SettingsEvent.FontPicked -> viewModelScope.launch {
                val result = userFonts.importFont(event.role, event.uri)
                if (result is FontImportResult.Error) {
                    val row = (_state.value.fonts[event.role] ?: FontRowUi(role = event.role)).copy(error = true)
                    _state.value = _state.value.copy(fonts = _state.value.fonts + (event.role to row))
                }
                // Ok: el flow de fontPaths() ya trae la ruta nueva y actualiza la vista previa en vivo.
            }
            is SettingsEvent.FontReset -> viewModelScope.launch { userFonts.reset(event.role) }
            is SettingsEvent.FontErrorDismissed -> {
                val row = _state.value.fonts[event.role]?.copy(error = false) ?: return
                _state.value = _state.value.copy(fonts = _state.value.fonts + (event.role to row))
            }
            SettingsEvent.Back -> emit(SettingsEffect.Close)
        }
    }

    private fun emit(effect: SettingsEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }
}

private data class SettingsPrefs(
    val open: Boolean,
    val businesses: Boolean,
    val radars: Boolean,
    val paths: Map<FontRole, String?>,
)
