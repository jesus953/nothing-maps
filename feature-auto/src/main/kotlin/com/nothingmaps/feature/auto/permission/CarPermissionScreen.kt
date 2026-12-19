package com.nothingmaps.feature.auto.permission

import android.Manifest
import android.os.Build
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Template
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nothingmaps.core.model.LocationProvider
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.icons.CarIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Permiso de ubicación desde el coche (plan-auto.md §2.4 y §5.3 «Permiso»; brief §10.5): `MessageTemplate` con el
 * aviso amarillo, «Nothing Maps necesita tu ubicación» / «Acepta el permiso en el móvil» y «Conceder» (rojo), que
 * abre el diálogo del sistema en el móvil (`CarContext.requestPermissions`). Pide también el de notificaciones
 * (Android 13+) para que se vea la del servicio de navegación. Si se acepta en el móvil por otro camino, pasa sola
 * (comprueba cada 2 s mientras está a la vista). [onGranted] la quita de la pila.
 */
class CarPermissionScreen(
    carContext: CarContext,
    private val location: LocationProvider,
    private val onGranted: () -> Unit,
) : Screen(carContext) {

    private var done = false

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (location.hasPermission()) grant()
                    delay(POLL_MS)
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val rojo = NColors.rojo.toArgb()
        val grant = Action.Builder()
            .setTitle(carContext.getString(R.string.car_permiso_boton))
            .setBackgroundColor(CarColor.createCustom(rojo, rojo))
            // El diálogo sale en el móvil: solo con el coche parado.
            .setOnClickListener(ParkedOnlyOnClickListener.create { request() })
            .build()
        return MessageTemplate.Builder(carContext.getString(R.string.car_permiso_texto))
            .setTitle(carContext.getString(R.string.car_permiso_titulo))
            .setIcon(CarIcons.warningIcon(carContext))
            .addAction(grant)
            .build()
    }

    private fun request() {
        carContext.requestPermissions(permissions()) { _, _ ->
            if (location.hasPermission()) grant()
        }
    }

    private fun grant() {
        if (done) return
        done = true
        onGranted()
    }

    private companion object {
        const val POLL_MS = 2_000L

        fun permissions(): List<String> = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
