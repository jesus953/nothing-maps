package com.nothingmaps.feature.auto.mirror

import androidx.car.app.CarContext
import androidx.car.app.Screen
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.map.CarMap

/**
 * Edición básica: sin espejo de pantalla. «Versión» de los ajustes del coche solo muestra el número y el APK no lleva
 * ni la captura de pantalla ni el servicio de accesibilidad (están en `src/completa`).
 */
internal object MirrorEntry {
    const val AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun screen(carContext: CarContext, deps: CarDeps, carMap: CarMap): Screen? = null
}
