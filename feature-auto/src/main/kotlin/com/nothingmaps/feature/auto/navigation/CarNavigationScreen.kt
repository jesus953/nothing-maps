package com.nothingmaps.feature.auto.navigation

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.map.surface.SurfaceBanner
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.map.NavArrowMarker
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import com.nothingmaps.feature.auto.CarDeps
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapActions
import com.nothingmaps.feature.auto.map.CarMapScene
import com.nothingmaps.feature.auto.voice.carVoiceSupported
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Navegación en el coche (plan-auto.md §2.4/§2.5, T9.6; boceto radares-voz C): `NavigationTemplate` de solo mapa.
 *
 * Petición del cliente (DHU 8-oct): nada de las tarjetas de Android Auto. La maniobra («LUEGO» incluido) y la llegada
 * (hora, tiempo y km restantes, salir y voz) las pintamos nosotros en la superficie ([SurfacePanel.Navigation] →
 * `CarNavPanel`, las mismas `ManeuverCard`/`NavStatusSheet` del móvil), igual que el aviso de radar con su barra. El
 * clúster y el HUD siguen recibiendo el viaje por `NavigationManager.updateTrip` ([CarNavigationCoordinator]).
 * La tira del host [voz, micro, Salir] y la de mapa ([CarMapActions]) se quedan para coches sin pantalla táctil.
 *
 * La plantilla se repinta en el acto si cambia la maniobra o la fase y, si no, como mucho una vez por segundo.
 * La sesión la pone encima de Inicio cuando el motor empieza a navegar (venga del coche o del móvil); al terminar
 * vuelve sola a Inicio.
 *
 * [onVoiceSearch]: el micro de la tira (búsqueda por voz del coche, la hace ui-compose). Sin él, el micro recuerda
 * que se puede usar el Asistente.
 */
class CarNavigationScreen(
    carContext: CarContext,
    private val deps: CarDeps,
    private val carMap: CarMap,
    private val onVoiceSearch: (() -> Unit)? = null,
) : Screen(carContext) {

    private val format = FormatUseCase()
    private var skinMinimap = false
    private var mission = true
    private val presenter = CarNavigationPresenter(deps.engine.state, deps.radar.alert, deps.session, lifecycleScope, format)
    private val gate = InvalidateGate()

    init {
        CarMapActions.invalidateOnFollowingChange(this, carMap)
        lifecycleScope.launch { deps.prefs.mapSkin.collect { skinMinimap = it == "minimap"; invalidate() } }
        lifecycleScope.launch { deps.prefs.skinRouteMission.collect { mission = it; invalidate() } }
        // El altavoz de nuestra tarjeta cambia en el acto (sin esperar al siguiente estado del motor).
        lifecycleScope.launch { deps.voice.muted.drop(1).collect { scene(presenter.state.value)?.let(carMap::setScene) } }
        lifecycleScope.launch {
            presenter.state.collectLatest { st ->
                scene(st)?.let(carMap::setScene)
                if (st.arrived && !summaryShown) showSummary(st)
                val wait = gate.delayFor(st.structureKey, System.currentTimeMillis())
                if (wait > 0) delay(wait)
                gate.done(st.structureKey, System.currentTimeMillis())
                invalidate()
            }
        }
        lifecycleScope.launch {
            presenter.effects.collect { effect ->
                when (effect) {
                    CarNavEffect.Ended -> {
                        // Si entretanto la sesión ya ha puesto otra navegación encima, solo se quita esta.
                        val newer = screenManager.screenStack.any { it is CarNavigationScreen && it !== this@CarNavigationScreen }
                        if (newer) screenManager.remove(this@CarNavigationScreen) else screenManager.popToRoot()
                    }
                }
            }
        }
    }

    private var summaryShown = false

    /** Al llegar, el resumen encima (con «Cerrar»): sin él no había forma visible de terminar el viaje. */
    private fun showSummary(st: CarNavUiState) {
        summaryShown = true
        val summary = runCatching { deps.trip.summary() }.getOrNull() ?: return
        screenManager.push(
            CarTripSummaryScreen(
                carContext = carContext,
                carMap = carMap,
                destination = st.destinationTitle,
                summary = summary,
                mode = st.mode,
                plannedGeometry = st.route?.geometry.orEmpty(),
            ) { presenter.onEvent(CarNavEvent.CloseArrival) },
        )
    }

    /** Esta pantalla ya ha terminado su navegación y se está yendo (la sesión pone otra si empieza una nueva). */
    val finished: Boolean get() = presenter.isEnded

    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setBackgroundColor(black())
            .setActionStrip(actionStrip())
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()

    /** Las tarjetas de maniobra y llegada del móvil, pintadas en la superficie. */
    private fun panel(st: CarNavUiState): SurfacePanel.Navigation {
        val step = st.step
        val kind = if (st.arrived) ManeuverKind.LLEGADA else step?.kind ?: ManeuverKind.RECTO
        return SurfacePanel.Navigation(
            kind = kind,
            distanceText = if (st.arrived || step == null) "" else format.distance(st.distanceToManeuverM),
            streetName = if (st.arrived) st.destinationTitle else step?.road ?: step?.cue,
            nextKind = st.next?.kind?.takeIf { !st.arrived },
            nextStreetName = st.next?.let { it.road ?: it.cue },
            recalculating = !st.arrived && (st.loading || st.recalculating || step == null),
            arrivalTime = if (st.etaEpochMs > 0) format.clock(st.etaEpochMs, ZoneId.systemDefault()) else "--:--",
            summary = "${format.duration(st.remainingS).uppercase()} · ${format.distance(st.remainingM).uppercase()}",
            voiceMuted = deps.voice.muted.value,
            onClose = { presenter.onEvent(if (st.arrived) CarNavEvent.CloseArrival else CarNavEvent.Stop) },
            onVoice = { deps.voice.toggleMute() },
            nextLabel = st.next?.kind?.let { carContext.getString(nextLabelRes(it)) }.orEmpty(),
            remainingMin = if (st.arrived) "0" else maxOf(1, kotlin.math.ceil(st.remainingS / 60.0).toInt()).toString(),
            // Coma decimal en español y portugués, punto en inglés (con un decimal no hay separador de miles).
            remainingKm = String.format(Lang.current.locale, "%.1f", st.remainingM / 1000.0),
            arrivalLabel = carContext.getString(R.string.car_mm_llegada),
            minLabel = carContext.getString(R.string.car_mm_min),
            kmLabel = carContext.getString(R.string.car_mm_km),
        )
    }

    private fun nextLabelRes(kind: ManeuverKind): Int = when (kind) {
        ManeuverKind.DERECHA, ManeuverKind.LEVE_DERECHA -> R.string.car_mm_luego_derecha
        ManeuverKind.IZQUIERDA, ManeuverKind.LEVE_IZQUIERDA -> R.string.car_mm_luego_izquierda
        ManeuverKind.ROTONDA -> R.string.car_mm_luego_rotonda
        ManeuverKind.CAMBIO_SENTIDO -> R.string.car_mm_luego_vuelta
        ManeuverKind.LLEGADA -> R.string.car_mm_destino
        ManeuverKind.RECTO -> R.string.car_mm_luego_recto
    }

    /**
     * Solo el micro (búsqueda por voz): salir y silenciar a Hera están en nuestra tarjeta (✕ y altavoz); el cliente no
     * quiere repetirlos con los botones de Android Auto (8-oct).
     */
    private fun actionStrip(): ActionStrip {
        val mic = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.mic))
            .setOnClickListener { openVoiceSearch() }
            .build()
        // ⚙ también en ruta (24-nov: al iniciar un destino desaparecía y no se podía cambiar skin, hora ni voz).
        val ajustes = Action.Builder()
            .setIcon(CarIcons.actionIcon(carContext, NIcons.ajustes))
            .setOnClickListener {
                screenManager.push(com.nothingmaps.feature.auto.settings.CarSettingsScreen(carContext, deps, carMap))
            }
            .build()
        val strip = ActionStrip.Builder().addAction(ajustes).addAction(mic)
        if (skinMinimap) {
            // Misión (rosa) / Destino (turquesa): la variante de la ruta de la skin; avisa del cambio con un mensaje.
            strip.addAction(
                Action.Builder()
                    .setIcon(CarIcons.actionIcon(carContext, NIcons.ruta))
                    .setOnClickListener {
                        val next = !mission
                        lifecycleScope.launch { deps.prefs.setSkinRouteMission(next) }
                        CarToast.makeText(
                            carContext,
                            carContext.getString(if (next) R.string.car_ruta_mision_larga else R.string.car_ruta_destino_larga),
                            CarToast.LENGTH_SHORT,
                        ).show()
                    }
                    .build(),
            )
            // «Salir» con su nombre, bien a la vista (24-nov): termina la ruta.
            strip.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_salir))
                    .setOnClickListener { presenter.onEvent(if (presenter.state.value.arrived) CarNavEvent.CloseArrival else CarNavEvent.Stop) }
                    .build(),
            )
        }
        return strip.build()
    }

    private fun openVoiceSearch() {
        val open = onVoiceSearch
        if (open != null && carVoiceSupported(carContext)) {
            open()
        } else {
            CarToast.makeText(carContext, carContext.getString(R.string.car_voz_no_disponible), CarToast.LENGTH_LONG).show()
        }
    }

    private fun scene(st: CarNavUiState): CarMapScene.Navigation? {
        val route = st.route ?: return null
        return CarMapScene.Navigation(
            route = RouteDisplay(
                id = route.id,
                mode = route.mode,
                geometry = route.geometry,
                role = RouteRole.PRINCIPAL,
                traveledM = st.traveledM,
            ),
            arrow = st.position?.let { NavArrowMarker(it, st.bearingDeg ?: 0f) },
            speedKmh = st.speedKmh,
            speedLimitKmh = deps.radar.alert.value?.limitKmh ?: st.speedLimitKmh,
            radars = deps.radar.cameras.value,
            panel = panel(st),
            // Aviso de radar propio (petición del cliente, 8-oct): píldora negra con el icono amarillo y una barra que
            // se llena al acercarse, en lugar de la alerta del sistema de Android Auto (que no admite nuestro estilo).
            banner = st.radar?.let { r ->
                SurfaceBanner(
                    text = r.pill,
                    iconRes = NIcons.radar,
                    iconArgb = NColors.amarillo.toArgb(),
                    alert = r.overLimit,
                    progress = r.progress,
                )
            },
        )
    }

    private fun black(): CarColor {
        val negro = NColors.negro.toArgb()
        return CarColor.createCustom(negro, negro)
    }

}

/** Freno de repintado (plan-auto.md §2.5): en el acto si cambia [key]; si no, una vez por [minIntervalMs]. Puro. */
class InvalidateGate(private val minIntervalMs: Long = 1_000) {
    private var lastKey: Any? = UNSET
    private var lastMs = 0L

    /** Cuánto esperar antes de repintar (0 = ya). */
    fun delayFor(key: Any?, nowMs: Long): Long =
        if (key != lastKey) 0 else (lastMs + minIntervalMs - nowMs).coerceAtLeast(0)

    fun done(key: Any?, nowMs: Long) {
        lastKey = key
        lastMs = nowMs
    }

    private companion object {
        val UNSET = Any()
    }
}
