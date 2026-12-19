package com.nothingmaps.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.CarMicSource
import com.nothingmaps.core.model.CarVoiceMode
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.Units
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Implementación persistente de [AppPreferences] con DataStore Preferences (T8.4: sustituye al `DefaultAppPreferences`
 * en memoria de D-07, que perdía `openPlaceSheet` y las fuentes elegidas al cerrar la app). El [DataStore] concreto
 * lo construye [com.nothingmaps.app.di.PreferencesModule] apuntando a `filesDir/datastore/app_preferences.preferences_pb`
 * en producción; los tests le pasan uno propio sobre un directorio temporal para comprobar que sobrevive a "reabrir la app".
 *
 * Los valores por defecto son los mismos que tenía la implementación en memoria: [RouteOptions] de fábrica,
 * [Units.KM], `houseNumbers = true`, `openPlaceSheet = true` (F8a/D-46), `showBusinesses = true` y fuentes de rol a `null` (fábrica).
 *
 * Las rutas de fuente se validan al leerlas: si el fichero ya no existe en disco (borrado a mano, restauración de
 * backup sin los ficheros, etc.) se devuelve `null` en vez de una ruta rota, sin tocar lo guardado en DataStore.
 */
@Singleton
class DataStoreAppPreferences @Inject constructor(
    private val store: DataStore<Preferences>,
) : AppPreferences {

    private val avoidTollsKey = booleanPreferencesKey("route_avoid_tolls")
    private val avoidHighwaysKey = booleanPreferencesKey("route_avoid_highways")
    private val avoidFerriesKey = booleanPreferencesKey("route_avoid_ferries")
    private val preferCyclewaysKey = booleanPreferencesKey("route_prefer_cycleways")
    private val useHillsKey = doublePreferencesKey("route_use_hills")
    private val unitsKey = stringPreferencesKey("units")
    private val houseNumbersKey = booleanPreferencesKey("house_numbers")
    private val openPlaceSheetKey = booleanPreferencesKey("open_place_sheet")
    private val showBusinessesKey = booleanPreferencesKey("show_businesses")
    private val showRadarsKey = booleanPreferencesKey("show_radars")
    private val voiceGuidanceKey = booleanPreferencesKey("voice_guidance")
    private val heraPhrasesKey = booleanPreferencesKey("hera_phrases")
    private val voiceAutoGoKey = booleanPreferencesKey("voice_auto_go")
    private val voiceOnlineKey = booleanPreferencesKey("voice_online")
    private val essentialStyleKey = booleanPreferencesKey("essential_style")
    private val carVoiceModeKey = stringPreferencesKey("car_voice_mode")
    private val mapSkinKey = stringPreferencesKey("map_skin")
    private val skinMissionKey = androidx.datastore.preferences.core.booleanPreferencesKey("skin_route_mission")
    private val skinHourKey = androidx.datastore.preferences.core.floatPreferencesKey("skin_hour")
    private val skinWeatherKey = stringPreferencesKey("skin_weather")
    private val carMicSourceKey = stringPreferencesKey("car_mic_source")
    private fun fontPathKey(role: FontRole) = stringPreferencesKey("font_path_${role.name.lowercase()}")

    override val routeOptions: Flow<RouteOptions> = store.data.map { prefs ->
        val defaults = RouteOptions()
        RouteOptions(
            avoidTolls = prefs[avoidTollsKey] ?: defaults.avoidTolls,
            avoidHighways = prefs[avoidHighwaysKey] ?: defaults.avoidHighways,
            avoidFerries = prefs[avoidFerriesKey] ?: defaults.avoidFerries,
            preferCycleways = prefs[preferCyclewaysKey] ?: defaults.preferCycleways,
            useHills = prefs[useHillsKey] ?: defaults.useHills,
        )
    }

    override val units: Flow<Units> = store.data.map { prefs ->
        prefs[unitsKey]?.let { name -> runCatching { Units.valueOf(name) }.getOrNull() } ?: Units.KM
    }

    override val houseNumbers: Flow<Boolean> = store.data.map { it[houseNumbersKey] ?: true }

    override val openPlaceSheet: Flow<Boolean> = store.data.map { it[openPlaceSheetKey] ?: true }

    override suspend fun setOpenPlaceSheet(enabled: Boolean) {
        store.edit { it[openPlaceSheetKey] = enabled }
    }

    override val showBusinesses: Flow<Boolean> = store.data.map { it[showBusinessesKey] ?: true }

    override suspend fun setShowBusinesses(enabled: Boolean) {
        store.edit { it[showBusinessesKey] = enabled }
    }

    override val showRadars: Flow<Boolean> = store.data.map { it[showRadarsKey] ?: false }

    override suspend fun setShowRadars(enabled: Boolean) {
        store.edit { it[showRadarsKey] = enabled }
    }

    override val voiceGuidance: Flow<Boolean> = store.data.map { it[voiceGuidanceKey] ?: true }

    override suspend fun setVoiceGuidance(enabled: Boolean) {
        store.edit { it[voiceGuidanceKey] = enabled }
    }

    override val heraPhrases: Flow<Boolean> = store.data.map { it[heraPhrasesKey] ?: true }

    override suspend fun setHeraPhrases(enabled: Boolean) {
        store.edit { it[heraPhrasesKey] = enabled }
    }

    override val carVoiceMode: Flow<CarVoiceMode> = store.data.map { prefs ->
        prefs[carVoiceModeKey]?.let { name -> CarVoiceMode.entries.firstOrNull { it.name == name } } ?: CarVoiceMode.TODO
    }

    override suspend fun setCarVoiceMode(mode: CarVoiceMode) {
        store.edit { it[carVoiceModeKey] = mode.name }
    }

    override val mapSkin: Flow<String> = store.data.map { it[mapSkinKey] ?: "nothing" }

    override suspend fun setMapSkin(id: String) {
        store.edit { it[mapSkinKey] = id }
    }

    override val skinRouteMission: Flow<Boolean> = store.data.map { it[skinMissionKey] ?: true }

    override suspend fun setSkinRouteMission(mission: Boolean) {
        store.edit { it[skinMissionKey] = mission }
    }

    override val skinHour: Flow<Float> = store.data.map { it[skinHourKey] ?: -1f }

    override suspend fun setSkinHour(hour: Float) {
        store.edit { it[skinHourKey] = hour }
    }

    override val skinWeather: Flow<String> = store.data.map { it[skinWeatherKey] ?: "auto" }

    override suspend fun setSkinWeather(weather: String) {
        store.edit { it[skinWeatherKey] = weather }
    }

    override val carMicSource: Flow<CarMicSource> = store.data.map { prefs ->
        prefs[carMicSourceKey]?.let { name -> CarMicSource.entries.firstOrNull { it.name == name } } ?: CarMicSource.COCHE
    }

    override suspend fun setCarMicSource(source: CarMicSource) {
        store.edit { it[carMicSourceKey] = source.name }
    }

    override val voiceAutoGo: Flow<Boolean> = store.data.map { it[voiceAutoGoKey] ?: true }

    override suspend fun setVoiceAutoGo(enabled: Boolean) {
        store.edit { it[voiceAutoGoKey] = enabled }
    }

    override val voiceOnline: Flow<Boolean> = store.data.map { it[voiceOnlineKey] ?: false }

    override suspend fun setVoiceOnline(enabled: Boolean) {
        store.edit { it[voiceOnlineKey] = enabled }
    }

    override val essentialStyle: Flow<Boolean> = store.data.map { it[essentialStyleKey] ?: false }

    override suspend fun setEssentialStyle(enabled: Boolean) {
        store.edit { it[essentialStyleKey] = enabled }
    }

    override fun fontPath(role: FontRole): Flow<String?> = store.data.map { prefs ->
        prefs[fontPathKey(role)]?.takeIf { path -> File(path).exists() }
    }

    override suspend fun setFontPath(role: FontRole, path: String?) {
        store.edit { prefs ->
            if (path == null) prefs.remove(fontPathKey(role)) else prefs[fontPathKey(role)] = path
        }
    }
}
