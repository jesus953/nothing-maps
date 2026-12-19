package com.nothingmaps.feature.auto.map

import android.content.Context
import com.nothingmaps.core.map.MapSkins
import com.nothingmaps.core.model.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.WeakHashMap

/**
 * La skin elegida, también en el mapa del móvil: conecta los ajustes (skin, hora, clima, color de ruta) con
 * [MapSkins], que es lo que mira `NothingMap`. Vive aquí porque este módulo es el que conoce [EngineSkinLayer].
 */
object PhoneSkins {
    private val layers: MutableSet<EngineSkinLayer> = Collections.newSetFromMap(WeakHashMap())
    private var hour = -1f
    private var weather = "auto"
    private var mission = true

    /** Llamar una vez al abrir la app (hilo principal). [scope] = el de la actividad. */
    fun install(scope: CoroutineScope, prefs: AppPreferences) {
        MapSkins.factory = { context: Context, id: String ->
            EngineSkinLayer.forSkin(context, id)?.also {
                it.setDynamics(hour, weather)
                it.setMission(mission)
                layers.add(it)
            }
        }
        scope.launch { prefs.mapSkin.collect { MapSkins.skinId.value = it } }
        scope.launch {
            combine(prefs.skinHour, prefs.skinWeather) { h, w -> h to w }.collect { (h, w) ->
                hour = h
                weather = w
                layers.forEach { it.setDynamics(h, w) }
            }
        }
        scope.launch {
            prefs.skinRouteMission.collect { m ->
                mission = m
                layers.forEach { it.setMission(m) }
            }
        }
    }
}
