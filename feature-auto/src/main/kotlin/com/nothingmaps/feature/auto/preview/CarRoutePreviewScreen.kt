package com.nothingmaps.feature.auto.preview

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.map.surface.SurfaceBanner
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Waypoint
import com.nothingmaps.core.ui.components.composite.car.CarRouteCardOption
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.common.CarMessageScreen
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapActions
import com.nothingmaps.feature.auto.map.CarMapScene
import kotlinx.coroutines.launch

/**
 * Vista previa del coche (plan-auto.md §2.4/§2.5, T9.7) con la principal y la alternativa (D-32: `alternates = 1`).
 *
 * Petición del cliente (DHU 8-oct): nada de la tarjeta de Android Auto. La plantilla es `NavigationTemplate` de solo
 * mapa y la tarjeta la pintamos nosotros en la superficie ([SurfacePanel.RoutePreview] → `CarRouteCard`, el estilo del
 * planificador del móvil: minutos en Doto, meta, «Alternativa · … · ELEGIR» e «Iniciar» en el acento); los toques
 * llegan por `SurfaceCallback.onClick`. Tocar «Elegir» o la línea en el propio mapa (`CarMap.setOnRouteClick`, T9.5)
 * intercambia los roles (principal roja, la otra `g36`, §5) sin recalcular. Para coches sin pantalla táctil (mando
 * giratorio o panel), la tira del host repite «Iniciar» y «atrás». Sin rutas (sin red o 0 resultados): la plantilla
 * de [CarMessageScreen] con «Reintentar».
 */
class CarRoutePreviewScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
    destinationPlaceId: String,
    destinationName: String,
    destinationLat: Double,
    destinationLon: Double,
    /** «Ir directo» de la búsqueda por voz: cuenta atrás de 10 s con barra en el mapa y arranca sola. */
    private val autoStart: Boolean = false,
) : Screen(carContext) {

    /** Inicio de la cuenta atrás (`SystemClock.uptimeMillis`); null = sin cuenta atrás o ya terminada/cancelada. */
    private var countdownStartMs: Long? = null
    private var countdownJob: kotlinx.coroutines.Job? = null

    private val destination = LatLng(destinationLat, destinationLon)
    private val presenter = CarRoutePreviewPresenter(
        destination = Waypoint(position = destination, name = destinationName, placeId = destinationPlaceId),
        destinationTitle = destinationName,
        routing = deps.routing,
        location = deps.location,
        preferences = deps.prefs,
        routeSelection = deps.routeSelection,
        session = deps.session,
        scope = lifecycleScope,
    )

    /** Instantánea del origen para dibujarlo en el mapa (§5: «origen (puck) y destino (pin)»); no se sigue en vivo. */
    private var puck: PuckMarker? = null
    private var lastScene: CarMapScene.Preview? = null

    init {
        lifecycleScope.launch {
            puck = runCatching { deps.location.lastKnown() }.getOrNull()
                ?.let { PuckMarker(it.position, it.accuracyM, it.bearingDeg, it.speedMps) }
        }
        CarMapActions.invalidateOnFollowingChange(this, carMap)
        carMap.setOnRouteClick { routeId -> presenter.selectById(routeId) }
        lifecycleScope.launch {
            presenter.state.collect { st ->
                maybeStartCountdown(st)
                scene(st)?.let { lastScene = it; carMap.setScene(it) }
                invalidate()
            }
        }
        lifecycleScope.launch {
            presenter.effects.collect { effect ->
                when (effect) {
                    CarRoutePreviewEffect.Started -> Unit // NothingCarSession ve el motor navegando y pone Navegación sola.
                }
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                carMap.setOnRouteClick(null)
                // La tarjeta es nuestra, no del host: al salir (atrás, Iniciar) se quita aunque la pantalla de debajo
                // no cambie la escena.
                lastScene?.let { carMap.setScene(it.copy(panel = null, banner = null)) }
            }
        })
    }

    override fun onGetTemplate(): Template {
        val st = presenter.state.value
        if (st.error != null) return CarMessageScreen.template(carContext, st.error) { presenter.onEvent(CarRoutePreviewEvent.Retry) }
        return NavigationTemplate.Builder()
            .setActionStrip(actionStrip())
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()
    }

    /**
     * `NavigationTemplate` exige una tira: solo «atrás». «Iniciar» va únicamente en nuestra tarjeta (el cliente no quiere
     * el botón de Android Auto, 8-oct).
     */
    private fun actionStrip(): ActionStrip {
        val back = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.atras))
            .setOnClickListener { screenManager.pop() }
            .build()
        return ActionStrip.Builder().addAction(back).build()
    }

    private fun scene(st: CarRoutePreviewUiState): CarMapScene.Preview? {
        if (st.error != null) return null
        val displays = st.routes.mapIndexed { index, route ->
            RouteDisplay(
                id = route.id,
                mode = route.mode,
                geometry = route.geometry,
                role = if (index == st.selected) RouteRole.PRINCIPAL else RouteRole.ALTERNATIVA,
                bubble = st.options.getOrNull(index)?.durationText,
            )
        }
        val banner = countdownStartMs?.let { start ->
            SurfaceBanner(
                text = carContext.getString(R.string.car_iniciando_en),
                iconRes = NIcons.navegar,
                iconArgb = NColors.rojo.toArgb(),
                countdownStartMs = start,
                countdownMs = AUTO_START_MS,
            )
        }
        return CarMapScene.Preview(displays, destination, puck, banner, panel(st))
    }

    private fun panel(st: CarRoutePreviewUiState) = SurfacePanel.RoutePreview(
        title = st.destinationTitle,
        options = st.options.map { o ->
            CarRouteCardOption(
                minutes = o.minutesText,
                meta = o.detailText,
                via = o.viaText,
                timeLabel = o.durationText,
                distanceLabel = o.distanceText,
            )
        },
        selected = st.selected,
        loading = st.loading,
        loadingLabel = carContext.getString(R.string.car_calculando),
        startLabel = carContext.getString(R.string.car_iniciar),
        onBack = { screenManager.pop() },
        onSelect = { index -> presenter.onEvent(CarRoutePreviewEvent.Selected(index)) },
        onStart = ::start,
        countdownStartMs = countdownStartMs,
        countdownMs = AUTO_START_MS,
    )

    private fun start() {
        countdownJob?.cancel()
        countdownStartMs = null
        presenter.onEvent(CarRoutePreviewEvent.Start)
    }

    /** Con las rutas ya calculadas, una sola vez: 10 s y «Iniciar» con la elegida (la que esté marcada al acabar). */
    private fun maybeStartCountdown(st: CarRoutePreviewUiState) {
        if (!autoStart || countdownJob != null || st.loading || st.error != null || st.options.isEmpty()) return
        countdownStartMs = android.os.SystemClock.uptimeMillis()
        countdownJob = lifecycleScope.launch {
            kotlinx.coroutines.delay(AUTO_START_MS)
            countdownStartMs = null
            presenter.onEvent(CarRoutePreviewEvent.Start)
        }
    }

    private companion object {
        /** Lo mismo que el móvil (`SearchViewModel.AUTO_PICK_MS`). */
        const val AUTO_START_MS = 10_000L
    }
}
