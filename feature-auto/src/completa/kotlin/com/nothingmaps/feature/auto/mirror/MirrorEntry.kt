package com.nothingmaps.feature.auto.mirror

import androidx.car.app.CarContext
import androidx.car.app.Screen
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.map.CarMap

/** Edición Completa: 7 toques en «Versión» abren el espejo de pantalla ([CarMirrorScreen]). */
internal object MirrorEntry {
    const val AVAILABLE = true

    fun screen(carContext: CarContext, deps: CarDeps, carMap: CarMap): Screen? =
        CarMirrorScreen(carContext, carMap, deps.location)
}
