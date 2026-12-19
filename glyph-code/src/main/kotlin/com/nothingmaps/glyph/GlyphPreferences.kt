package com.nothingmaps.glyph

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.glyphStore: DataStore<Preferences> by preferencesDataStore("glyph")

/**
 * El botón "Glyph" se recuerda POR MODO. Valores por defecto: coche APAGADO (en el coche las luces molestan),
 * a pie y bici ENCENDIDO. "showButton" oculta el botón en dispositivos sin Glyph o si el usuario no lo quiere.
 */
class GlyphPreferences(private val context: Context) {
    private fun key(mode: TravelMode) = booleanPreferencesKey("enabled_${mode.name.lowercase()}")
    private val showKey = booleanPreferencesKey("show_button")
    private val mirrorKey = booleanPreferencesKey("mirror")

    fun default(mode: TravelMode) = mode != TravelMode.COCHE

    fun enabledFor(mode: TravelMode): Flow<Boolean> = context.glyphStore.data.map { it[key(mode)] ?: default(mode) }
    suspend fun setEnabled(mode: TravelMode, value: Boolean) { context.glyphStore.edit { it[key(mode)] = value } }

    val showButton: Flow<Boolean> = context.glyphStore.data.map { it[showKey] ?: true }
    suspend fun setShowButton(v: Boolean) { context.glyphStore.edit { it[showKey] = v } }

    val mirror: Flow<Boolean> = context.glyphStore.data.map { it[mirrorKey] ?: false }
    suspend fun setMirror(v: Boolean) { context.glyphStore.edit { it[mirrorKey] = v } }
}
