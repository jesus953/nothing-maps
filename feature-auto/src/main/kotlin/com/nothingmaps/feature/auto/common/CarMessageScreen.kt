package com.nothingmaps.feature.auto.common

import androidx.car.app.CarContext
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.compose.ui.graphics.toArgb
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.icons.CarIcons

/**
 * Los tres errores de datos del coche (plan-auto.md §2.5, brief §10.6): sin red y sin ruta/resultado guardado, sin
 * resultados de Photon, o Valhalla/Photon devuelven un fallo de servidor. El permiso de ubicación NO es uno de
 * estos: lo resuelve `fa/permission/CarPermissionScreen.kt` (T9.6).
 */
enum class CarError { SIN_CONEXION, SIN_RESULTADOS, SERVIDOR, NO_OIDO }

/**
 * `MessageTemplate` de un [CarError] (brief §10.6: «Sin conexión · no se puede calcular la ruta» con el icono de
 * aviso amarillo), compartido por Buscar y Vista previa. No es una pantalla aparte que se apila: Buscar lo usa como
 * mensaje de «sin resultados» de su propia `SearchTemplate` y Vista previa lo devuelve en vez de la plantilla de
 * rutas cuando no hay ninguna que mostrar (igual que Navegación intercambia plantillas según su estado, T9.6).
 * [onRetry] añade «Reintentar»; se omite en SIN_RESULTADOS (escribir o decir otra cosa es el único «reintento»).
 */
object CarMessageScreen {

    fun text(carContext: CarContext, error: CarError): String = when (error) {
        CarError.SIN_CONEXION -> carContext.getString(R.string.car_sin_conexion)
        CarError.SIN_RESULTADOS -> carContext.getString(R.string.car_sin_resultados)
        CarError.SERVIDOR -> carContext.getString(R.string.car_error_ruta)
        CarError.NO_OIDO -> carContext.getString(R.string.car_voz_no_oido)
    }

    fun template(carContext: CarContext, error: CarError, onRetry: (() -> Unit)? = null): Template {
        val builder = MessageTemplate.Builder(text(carContext, error))
            .setIcon(CarIcons.warningIcon(carContext))
            .setHeaderAction(Action.BACK)
        if (onRetry != null && error != CarError.SIN_RESULTADOS) {
            val rojo = NColors.rojo.toArgb() // D-33/Essential: el acento vigente, nunca un rojo fijo.
            builder.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_reintentar))
                    .setBackgroundColor(CarColor.createCustom(rojo, rojo))
                    .setOnClickListener(onRetry)
                    .build(),
            )
        }
        return builder.build()
    }
}
