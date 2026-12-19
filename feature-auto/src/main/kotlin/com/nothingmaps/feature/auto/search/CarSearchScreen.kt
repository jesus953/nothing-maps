package com.nothingmaps.feature.auto.search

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
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.ui.components.composite.car.CarListEntry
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
import com.nothingmaps.feature.auto.voice.CarVoiceScreen
import com.nothingmaps.feature.auto.voice.carVoiceSupported
import kotlinx.coroutines.launch

/**
 * Buscar del coche (plan-auto.md §2.4/§2.5, T9.7) con nuestro estilo (petición del cliente, 8-oct): `NavigationTemplate`
 * de solo mapa y la tarjeta [SurfacePanel.Search] (`CarSearchCard`) encima. Al abrir: Casa, Trabajo, guardados y
 * recientes del móvil. El campo «Buscar destino…» abre el teclado de Android Auto ([CarKeyboardScreen], lo único que
 * no podemos pintar) y, al pulsar Intro, los resultados salen en la tarjeta (guardados que coinciden primero, luego
 * Photon por cercanía). Arrastrar desplaza la lista; elegir una fila abre la vista previa.
 */
class CarSearchScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
    /** Texto que ya hay que buscar (el Asistente pidió un sitio que no se encontró solo). */
    initialQuery: String? = null,
) : Screen(carContext) {

    private val presenter = CarSearchPresenter(
        geocoder = deps.geocoder,
        location = deps.location,
        placeCache = deps.placeCache,
        scope = lifecycleScope,
        maxRows = MAX_RESULTS,
        savedPlaces = deps.savedPlaces,
        recents = deps.recents,
    )
    private var puck: PuckMarker? = null

    init {
        initialQuery?.takeIf { it.isNotBlank() }?.let {
            presenter.onEvent(CarSearchEvent.QueryChanged(it))
            presenter.onEvent(CarSearchEvent.Submitted(it))
        }
        lifecycleScope.launch {
            puck = runCatching { deps.location.lastKnown() }.getOrNull()
                ?.let { PuckMarker(it.position, it.accuracyM, it.bearingDeg, it.speedMps) }
            showPanel()
        }
        lifecycleScope.launch { presenter.state.collect { showPanel() } }
        lifecycleScope.launch {
            presenter.effects.collect { effect ->
                when (effect) {
                    is CarSearchEffect.OpenPreview -> screenManager.push(
                        CarRoutePreviewScreen(carContext, deps, carMap, effect.placeId, effect.name, effect.lat, effect.lon),
                    )
                }
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            // Al volver de la vista previa o del teclado, la tarjeta vuelve a estar encima del mapa.
            override fun onStart(owner: LifecycleOwner) = showPanel()

            // Al salir (atrás), Inicio sin la tarjeta. No en onStop: la vista previa ya habría puesto su escena.
            override fun onDestroy(owner: LifecycleOwner) = carMap.setScene(CarMapScene.Explore(puck))
        })
    }

    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setActionStrip(actionStrip())
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()

    /** `NavigationTemplate` exige una tira: «atrás» (el micro y el campo de texto van en la tarjeta). */
    private fun actionStrip(): ActionStrip =
        ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(CarIcons.actionIcon(carContext, NIcons.atras))
                    .setOnClickListener { screenManager.pop() }
                    .build(),
            )
            .build()

    private fun showPanel() {
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
        val st = presenter.state.value
        val typed = st.query.trim().length >= 2
        val entries = if (typed) resultEntries(st) else shortcutEntries(st)
        val message = when {
            st.loading -> null
            st.error != null -> CarMessageScreen.text(carContext, st.error)
            !typed && entries.isEmpty() -> carContext.getString(R.string.car_buscar_vacio)
            else -> null
        }
        carMap.setScene(
            CarMapScene.Explore(
                puck = puck,
                panel = SurfacePanel.Search(
                    query = st.query,
                    hint = carContext.getString(R.string.car_buscar_hint),
                    entries = entries,
                    loading = st.loading,
                    message = message,
                    loadingLabel = carContext.getString(R.string.car_buscando),
                    onBack = { screenManager.pop() },
                    onType = ::openKeyboard,
                    onMic = ::openVoiceSearch,
                    onPick = { id -> presenter.onEvent(CarSearchEvent.Picked(id)) },
                ),
            ),
        )
    }

    private fun shortcutEntries(st: CarSearchUiState): List<CarListEntry> {
        val special = st.shortcuts.filter { it.kind == CarRowKind.CASA || it.kind == CarRowKind.TRABAJO }
        val saved = st.shortcuts.filter { it.kind == CarRowKind.GUARDADO }
        val recent = st.shortcuts.filter { it.kind == CarRowKind.RECIENTE }
        return buildList {
            special.forEach { add(entry(it)) }
            if (saved.isNotEmpty()) add(CarListEntry.Header(carContext.getString(R.string.car_seccion_guardados)))
            saved.forEach { add(entry(it)) }
            if (recent.isNotEmpty()) add(CarListEntry.Header(carContext.getString(R.string.car_seccion_recientes)))
            recent.forEach { add(entry(it)) }
        }
    }

    private fun resultEntries(st: CarSearchUiState): List<CarListEntry> = buildList {
        if (st.saved.isNotEmpty()) add(CarListEntry.Header(carContext.getString(R.string.car_seccion_guardados)))
        st.saved.forEach { add(entry(it)) }
        if (st.rows.isNotEmpty()) add(CarListEntry.Header(carContext.getString(R.string.car_seccion_resultados)))
        st.rows.forEach { add(entry(it)) }
    }

    private fun entry(row: CarSearchRow): CarListEntry.Item {
        val (icon, tint) = when (row.kind) {
            CarRowKind.CASA -> NIcons.casa to null
            CarRowKind.TRABAJO -> NIcons.marcador to null // el mismo icono que el móvil
            CarRowKind.GUARDADO -> NIcons.estrellaLlena to NColors.amarillo
            CarRowKind.RECIENTE -> NIcons.reloj to NColors.g57
            CarRowKind.RESULTADO -> NIcons.marcador to null
        }
        // Resultados de Photon: la distancia ya va aparte; de detalle, solo la localidad o categoría.
        val subtitle = if (row.kind == CarRowKind.RESULTADO) row.subtitle.substringAfter(" · ", row.subtitle) else row.subtitle
        return CarListEntry.Item(
            key = row.placeId,
            icon = icon,
            title = row.title,
            subtitle = subtitle.takeIf { it.isNotBlank() && it != row.distance },
            trailing = row.distance,
            iconTint = tint,
        )
    }

    private fun openKeyboard() {
        screenManager.push(
            CarKeyboardScreen(carContext, presenter.state.value.query) { text ->
                presenter.onEvent(CarSearchEvent.QueryChanged(text))
                if (text.isNotBlank()) presenter.onEvent(CarSearchEvent.Submitted(text))
            },
        )
    }

    private fun openVoiceSearch() {
        if (carVoiceSupported(carContext)) {
            screenManager.push(CarVoiceScreen(carContext, deps, carMap))
        } else {
            CarToast.makeText(carContext, carContext.getString(R.string.car_voz_no_disponible), CarToast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val MAX_RESULTS = 12
    }
}
