package com.nothingmaps.feature.auto

import androidx.car.app.CarContext

/** La sesión de navegación viva del coche, para quien necesite pedirle algo desde fuera (la cara de «multimedia»). */
internal object CarSessionHolder {
    @Volatile var carContext: CarContext? = null
}
