package com.nothingmaps.feature.auto.voice

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.ui.components.composite.car.CarListEntry
import com.nothingmaps.core.ui.components.composite.car.CarVoicePhase
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.common.CarMessageScreen
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapActions
import com.nothingmaps.feature.auto.map.CarMapScene
import com.nothingmaps.feature.auto.preview.CarRoutePreviewScreen
import kotlinx.coroutines.launch

/**
 * Búsqueda por voz del coche (plan-radares-voz.md §6.2, boceto F10-D) con el estilo de la hoja «Escuchando» del móvil
 * (petición del cliente, 8-oct): `NavigationTemplate` de solo mapa y nuestra tarjeta ([SurfacePanel.Voice] →
 * `CarVoiceCard`) con lo que se va oyendo, la onda de puntos que sigue al micro del coche y el micro rojo. Con
 * resultados, la lista en la tarjeta (la más indicada con el marcador en el acento); tocar una abre la vista previa.
 * Con «Ir directo» activado va sola a la vista previa con cuenta atrás. La abren Inicio, Buscar y Navegación.
 */
class CarVoiceScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
) : Screen(carContext) {

    private val format = FormatUseCase()
    private val capture: CarVoiceCapture = CarAudioRecordVoiceCapture(carContext, deps.prefs, lifecycleScope)
    private val presenter = CarVoicePresenter(
        capture = capture,
        geocoder = deps.geocoder,
        location = deps.location,
        placeCache = deps.placeCache,
        preferences = deps.prefs,
        scope = lifecycleScope,
        savedPlaces = deps.savedPlaces,
        maxRows = MAX_ROWS,
        format = format,
    )
    private var puck: PuckMarker? = null

    init {
        lifecycleScope.launch {
            puck = runCatching { deps.location.lastKnown() }.getOrNull()
                ?.let { PuckMarker(it.position, it.accuracyM, it.bearingDeg, it.speedMps) }
            showPanel()
        }
        lifecycleScope.launch { presenter.state.collect { showPanel() } }
        lifecycleScope.launch {
            presenter.effects.collect { effect ->
                when (effect) {
                    is CarVoiceEffect.OpenPreview -> screenManager.push(
                        CarRoutePreviewScreen(carContext, deps, carMap, effect.placeId, effect.name, effect.lat, effect.lon, effect.autoStart),
                    )
                    is CarVoiceEffect.Close -> {
                        val msg = when (effect.reason) {
                            CarVoiceCloseReason.UNSUPPORTED -> R.string.car_voz_no_disponible
                            CarVoiceCloseReason.PERMISSION_DENIED -> R.string.car_voz_sin_permiso
                        }
                        CarToast.makeText(carContext, carContext.getString(msg), CarToast.LENGTH_LONG).show()
                        screenManager.pop()
                    }
                }
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = showPanel()
            override fun onDestroy(owner: LifecycleOwner) {
                capture.stop()
                // Lo que haya debajo (Inicio, Buscar, Navegación) vuelve a poner su escena; Inicio solo con cada fix.
                if (screenManager.top !is CarRoutePreviewScreen) carMap.setScene(CarMapScene.Explore(puck))
            }
        })
    }

    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setIcon(CarIcons.actionIcon(carContext, NIcons.atras))
                            .setOnClickListener { screenManager.pop() }
                            .build(),
                    )
                    .build(),
            )
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()

    private fun showPanel() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val st = presenter.state.value
        val (phase, section, text) = when (st) {
            is CarVoiceUiState.Listening -> Triple(
                CarVoicePhase.LISTENING,
                carContext.getString(R.string.car_escuchando),
                st.partialText,
            )
            is CarVoiceUiState.Results -> Triple(CarVoicePhase.RESULTS, carContext.getString(R.string.car_voz_resultados), st.heard)
            is CarVoiceUiState.Error -> Triple(
                CarVoicePhase.MESSAGE,
                carContext.getString(R.string.car_voz_titulo),
                CarMessageScreen.text(carContext, st.error),
            )
        }
        val entries = (st as? CarVoiceUiState.Results)?.let { r ->
            r.rows.mapIndexed { index, row ->
                val best = index == r.bestIndex
                CarListEntry.Item(
                    key = row.placeId,
                    icon = NIcons.marcador,
                    title = row.title,
                    subtitle = listOfNotNull(row.categoryLabel, row.locality).joinToString(" · ").ifBlank { null },
                    trailing = row.distanceM?.let(format::distance),
                    iconTint = if (best) NColors.rojo else NColors.g57,
                )
            }
        }.orEmpty()
        carMap.setScene(
            CarMapScene.Explore(
                puck = puck,
                panel = SurfacePanel.Voice(
                    phase = phase,
                    section = section,
                    text = text,
                    level = capture.level,
                    entries = entries,
                    micLabel = carContext.getString(R.string.car_voz_toca_repetir),
                    retryLabel = carContext.getString(R.string.car_reintentar),
                    onBack = { screenManager.pop() },
                    onMic = { presenter.onEvent(CarVoiceEvent.Retry) },
                    onPick = { id -> presenter.onEvent(CarVoiceEvent.Picked(id)) },
                ),
            ),
        )
    }

    private companion object {
        const val MAX_ROWS = 8
    }
}
