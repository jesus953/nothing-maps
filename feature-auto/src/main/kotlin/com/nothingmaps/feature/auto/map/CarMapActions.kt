package com.nothingmaps.feature.auto.map

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.navigation.model.PanModeListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.auto.icons.CarIcons
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Tira de mapa común a Inicio, Vista previa y Navegación (plan-auto.md §2.4): [PAN, +, −] y «Recentrar» solo si el
 * mapa ha dejado de seguir tras mover o acercar a mano ([CarMap.following] = false), como el botón de ubicar del
 * móvil. Iconos de `NIcons` tintados `g95` ([CarIcons]); el host limita la tira a 4 acciones solo con icono.
 *
 * Uso en una `Screen` con mapa:
 * ```
 * init { CarMapActions.invalidateOnFollowingChange(this, carMap) }
 * …Template.Builder()
 *     .setMapActionStrip(CarMapActions.strip(carContext, carMap))
 *     .setPanModeListener(CarMapActions.panModeListener)
 * ```
 */
object CarMapActions {

    /**
     * Con `Action.PAN` en la tira el host pide un `PanModeListener`. El modo PAN solo cambia por dónde llegan los
     * arrastres (`SurfaceCallback.onScroll`, que ya atiende [CarMapController]): aquí no hay nada que hacer.
     */
    val panModeListener: PanModeListener = PanModeListener { }

    /**
     * Solo «Recentrar», y solo si el mapa ha dejado de seguir; si no, ninguna tira (null). El cliente no quiere los
     * botones de Android Auto (8-oct): sin PAN ni +/−; se acerca con doble toque y pellizco, y se arrastra con el dedo.
     */
    fun strip(carContext: CarContext, carMap: CarMap): ActionStrip? {
        if (carMap.following.value) return null
        return ActionStrip.Builder()
            .addAction(iconAction(carContext, NIcons.ubicar) { carMap.onAction(CarMapAction.RECENTER) })
            .build()
    }

    /**
     * Repinta [screen] cada vez que cambia [CarMap.following] mientras está visible (aparece o desaparece
     * «Recentrar»). Al volver a verse, el host ya pide la plantilla de nuevo: el primer valor no repinta.
     */
    fun invalidateOnFollowingChange(screen: Screen, carMap: CarMap) {
        screen.lifecycleScope.launch {
            screen.repeatOnLifecycle(Lifecycle.State.STARTED) {
                carMap.following.drop(1).collect { screen.invalidate() }
            }
        }
    }

    private fun iconAction(carContext: CarContext, resId: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, resId))
            .setOnClickListener(onClick)
            .build()
}
