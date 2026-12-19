package com.nothingmaps.feature.auto.home

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapActions
import com.nothingmaps.feature.auto.map.CarMapScene
import com.nothingmaps.feature.auto.search.CarSearchScreen
import com.nothingmaps.feature.auto.voice.CarVoiceScreen
import com.nothingmaps.feature.auto.settings.CarSettingsScreen
import com.nothingmaps.feature.auto.voice.carVoiceSupported
import kotlinx.coroutines.launch

/**
 * Inicio del coche (plan-auto.md §2.4/§2.5, T9.7): `NavigationTemplate` sin `NavigationInfo` — mapa a sangre con el
 * puck (§7.3), tira [micro, Buscar] y la tira de mapa común ([CarMapActions]: PAN, +, −, «Recentrar» si se ha
 * movido). El permiso lo resuelve `fa/permission/CarPermissionScreen.kt` (T9.6) encima de esta pantalla.
 */
class CarHomeScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
) : Screen(carContext) {

    private val presenter = CarHomePresenter(deps.location, lifecycleScope)

    init {
        CarMapActions.invalidateOnFollowingChange(this, carMap)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = presenter.onStart()
            override fun onStop(owner: LifecycleOwner) = presenter.onStop()
        })
        lifecycleScope.launch {
            // Solo el mapa: la plantilla no depende del estado. Invalidarla con cada fix (1/s) hacía que el host la
            // recibiera de nuevo cada segundo y se perdían toques en la tira (p. ej. «Buscar»; prueba en DHU del 8-oct).
            presenter.state.collect { st -> carMap.setScene(CarMapScene.Explore(st.puck)) }
        }
        lifecycleScope.launch {
            presenter.effects.collect { effect ->
                when (effect) {
                    CarHomeEffect.NavigateToSearch -> screenManager.push(CarSearchScreen(carContext, deps, carMap))
                }
            }
        }
    }

    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setActionStrip(actionStrip())
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()

    private fun actionStrip(): ActionStrip {
        val mic = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.mic))
            .setOnClickListener { openVoiceSearch() }
            .build()
        val buscar = Action.Builder()
            .setTitle(carContext.getString(R.string.car_buscar))
            .setOnClickListener { presenter.onEvent(CarHomeEvent.OpenSearch) }
            .build()
        // ⚙: ajustes del coche (y, con 7 toques en «Versión», el espejo del móvil, T8.11).
        val ajustes = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.ajustes))
            .setOnClickListener { screenManager.push(CarSettingsScreen(carContext, deps, carMap)) }
            .build()
        return ActionStrip.Builder().addAction(ajustes).addAction(mic).addAction(buscar).build()
    }

    private fun openVoiceSearch() {
        if (carVoiceSupported(carContext)) {
            screenManager.push(CarVoiceScreen(carContext, deps, carMap))
        } else {
            CarToast.makeText(carContext, carContext.getString(R.string.car_voz_no_disponible), CarToast.LENGTH_LONG).show()
        }
    }
}
