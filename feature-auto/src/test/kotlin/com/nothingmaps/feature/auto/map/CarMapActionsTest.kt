package com.nothingmaps.feature.auto.map

import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tira de mapa común: sin botones de Android Auto (cliente, 8-oct); solo «Recentrar» tras mover. Robolectric +
 * `TestCarContext` (`sdk = [34]`, como `CarIconsTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarMapActionsTest {

    private val context = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())

    private class FakeCarMap(following: Boolean) : CarMap {
        override val following: StateFlow<Boolean> = MutableStateFlow(following)
        override fun setScene(scene: CarMapScene) = Unit
        override fun onAction(action: CarMapAction) = Unit
    }

    @Test
    fun siguiendoNoHayTira() {
        assertNull(CarMapActions.strip(context, FakeCarMap(following = true)))
    }

    @Test
    fun trasMoverSoloRecentrar() {
        val actions = CarMapActions.strip(context, FakeCarMap(following = false))!!.actions
        assertEquals(1, actions.size)
        assertNotNull(actions[0].icon)
        assertTrue(actions[0].title == null, "solo icono (límite del host)")
    }

    @Test
    fun laTiraValeParaLaPlantillaDeNavegacionConSuPanModeListener() {
        // NavigationTemplate valida la tira de mapa (ACTIONS_CONSTRAINTS_MAP): si no cumpliera, lanzaría aquí.
        val template = NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(Action.Builder().setTitle("Salir").setOnClickListener {}.build()).build())
            .setMapActionStrip(CarMapActions.strip(context, FakeCarMap(following = false))!!)
            .setPanModeListener(CarMapActions.panModeListener)
            .build()
        assertEquals(1, template.mapActionStrip!!.actions.size)
    }
}
