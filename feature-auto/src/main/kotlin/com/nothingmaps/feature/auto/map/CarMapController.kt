package com.nothingmaps.feature.auto.map

import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.util.Log
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.NavCamera
import com.nothingmaps.core.map.RadarPin
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.surface.SurfaceMapHost
import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * El mapa del coche (T9.5, plan-auto.md §2.3/§3, D-29): implementa [CarMap] para las pantallas y [SurfaceCallback]
 * para el host. Pinta con [SurfaceMapHost] (el mismo `NothingMapState`, estilo, rutas §5 y marcadores §7.3 del móvil)
 * en la `Surface` que da Android Auto, sigue el `Session.lifecycle` y traduce cada escena a cámara con
 * [CarCameraPolicy]:
 *  - **Inicio**: norte arriba a z16 siguiendo el puck.
 *  - **Vista previa**: todas las rutas y el destino encajados en el área visible; tocar una ruta la elige
 *    ([setOnRouteClick]).
 *  - **Navegación**: la misma cámara que el móvil ([NavCamera]: rumbo arriba, zoom por velocidad, `pitch 45°` en coche,
 *    flecha al 70 % del área ESTABLE), zoom manual ±2 y recentrar; al entrar, la ruta entera y de ahí a la flecha
 *    (nunca el mundo). Radares de la ruta en el mapa y velocímetro + límite en la superficie (boceto F10-C).
 *
 * Gestos del cliente (PROGRESO §2c): doble toque = acercar en el punto, pellizco, arrastre con inercia; cualquiera
 * suelta el seguimiento ([following] = false → la tira muestra «Recentrar»). Todo en el hilo principal: el host llama
 * al `SurfaceCallback` en él y las pantallas cambian la escena desde su `lifecycleScope`.
 *
 * Se crea una vez por sesión con [create] (la sesión se lo pasa a cada pantalla).
 */
class CarMapController private constructor(
    private val carContext: CarContext,
    private val host: SurfaceMapHost,
) : CarMap, SurfaceCallback, DefaultLifecycleObserver {

    private val policy = CarCameraPolicy()
    private val _following = MutableStateFlow(true)
    override val following: StateFlow<Boolean> = _following.asStateFlow()

    private var scene: CarMapScene? = null
    private var container: SurfaceContainer? = null
    private var borrower: SurfaceBorrower? = null
    private var routeClick: ((String) -> Unit)? = null
    private var radarsIn: List<LatLng>? = null
    private var radarPins: List<RadarPin> = emptyList()
    private var visible: Rect? = null
    private var stable: Rect? = null
    private var scrollEvents = 0
    private var skinId = EngineSkinLayer.SKIN_NOTHING
    private var skinLayer: EngineSkinLayer? = null
    private var skinHour = -1f
    private var routeMission = true
    private var skinWeather = "auto"
    private val debugGestures = CarMapDebugGestures(this, host)

    init {
        host.onUserGesture = {
            policy.onUserGesture()
            publishFollowing()
        }
    }

    // ---- CarMap --------------------------------------------------------------------------------------------

    override fun setScene(scene: CarMapScene) {
        this.scene = scene
        // Cámara antes que marcadores: el encuadre de entrada tiene que estar colocado cuando llegue la primera flecha
        // (la entrada se funde desde él).
        apply(policy.onScene(scene))
        when (scene) {
            is CarMapScene.Explore -> {
                host.setPanel(scene.panel)
                host.render(emptyList(), MapMarkers(puck = scene.puck))
                host.setSpeed(null, null)
                host.setBanner(null)
            }
            is CarMapScene.Preview -> {
                host.setPanel(scene.panel)
                host.render(scene.routes, MapMarkers(puck = scene.puck, destination = scene.destination))
                host.setSpeed(null, null)
                host.setBanner(scene.banner)
            }
            is CarMapScene.Navigation -> {
                host.setPanel(scene.panel)
                host.render(
                    listOf(scene.route),
                    MapMarkers(
                        navArrow = scene.arrow,
                        destination = scene.route.geometry.lastOrNull(),
                        radars = radarPinsFor(scene.radars),
                    ),
                )
                host.setSpeed(scene.speedKmh, scene.speedLimitKmh)
                host.setBanner(scene.banner)
            }
        }
        publishFollowing()
    }

    override fun onAction(action: CarMapAction) {
        apply(policy.onAction(action))
        publishFollowing()
    }

    /**
     * Skin del mapa: "nothing" deja el mapa de MapLibre; "minimap"/"blocks" ponen encima el motor propio.
     * Se puede cambiar en caliente (ajustes del coche).
     */
    fun setSkin(id: String) {
        if (id == skinId) return
        skinId = id
        Log.i(TAG, "skin del mapa: $id")
        com.nothingmaps.feature.auto.CarDiag.log(carContext, "skin del mapa: $id")
        skinLayer = EngineSkinLayer.forSkin(carContext.applicationContext, id)?.also { it.setDynamics(skinHour, skinWeather) }
        host.setSkinLayer(skinLayer)
        applyRouteVariant()
    }

    /** Variante de la ruta de la skin Minimapa: «Misión» (rosa) o «Destino» (azul); también tiñe la tarjeta. */
    fun setRouteMission(mission: Boolean) {
        routeMission = mission
        applyRouteVariant()
    }

    private fun applyRouteVariant() {
        skinLayer?.setMission(routeMission)
        val rgb = if (routeMission) EngineSkinLayer.ROUTE_MISSION else EngineSkinLayer.ROUTE_WAYPOINT
        host.setSkinCards(skinId == EngineSkinLayer.SKIN_MINIMAP, (0xFF000000 or rgb.toLong()).toInt())
    }

    /** Hora (negativa = automática) y clima ("auto" o fijo) de las skins dinámicas. */
    fun setSkinDynamics(hour: Float, weather: String) {
        skinHour = hour
        skinWeather = weather
        skinLayer?.setDynamics(hour, weather)
    }

    override fun setOnRouteClick(listener: ((routeId: String) -> Unit)?) {
        routeClick = listener
    }

    override fun lendSurface(borrower: SurfaceBorrower?) {
        val previous = this.borrower
        if (borrower === previous) return
        val c = container
        if (borrower != null) {
            Log.i(TAG, "superficie prestada")
            if (previous != null) previous.onSurface(null, 0, 0, 0) else host.detach()
            this.borrower = borrower
            c?.surface?.let { borrower.onSurface(it, c.width, c.height, c.dpi) }
        } else {
            Log.i(TAG, "superficie devuelta")
            previous?.onSurface(null, 0, 0, 0)
            this.borrower = null
            c?.surface?.let { host.attach(it, c.width, c.height, c.dpi) }
        }
    }

    // ---- Session.lifecycle -----------------------------------------------------------------------------------

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
        if (carContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) debugGestures.register(carContext)
    }

    override fun onStart(owner: LifecycleOwner) {
        registerSurface()
        host.onStart()
    }

    override fun onResume(owner: LifecycleOwner) {
        registerSurface()
        host.onResume()
    }

    /**
     * Pide la superficie del mapa al anfitrión. Android Auto arranca la sesión en segundo plano al conectar (antes de
     * que su servicio esté listo) y entonces la petición de `onCreate` se pierde sin avisar («Could not retrieve host
     * while dispatching call setSurfaceListener»): sin superficie, el mapa se quedaba en negro. Por eso se repite cada
     * vez que la app pasa a verse, mientras no haya llegado ninguna.
     */
    private fun registerSurface() {
        if (container != null) return
        runCatching { carContext.getCarService(AppManager::class.java).setSurfaceCallback(this) }
            .onFailure {
                Log.w(TAG, "no se pudo registrar la superficie", it)
                com.nothingmaps.feature.auto.CarDiag.log(carContext, "no se pudo registrar la superficie: $it")
            }
    }
    override fun onPause(owner: LifecycleOwner) = host.onPause()
    override fun onStop(owner: LifecycleOwner) = host.onStop()

    override fun onDestroy(owner: LifecycleOwner) {
        Log.i(TAG, "sesión destruida: se suelta la superficie")
        debugGestures.unregister(carContext)
        borrower?.onSurface(null, 0, 0, 0)
        borrower = null
        host.detach()
        host.setSkinLayer(null)
        skinLayer = null
        routeClick = null
        owner.lifecycle.removeObserver(this)
    }

    // ---- SurfaceCallback ---------------------------------------------------------------------------------

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        Log.i(TAG, "superficie: ${container.width}x${container.height} @${container.dpi} dpi")
        com.nothingmaps.feature.auto.CarDiag.log(carContext, "superficie: ${container.width}x${container.height} @${container.dpi} dpi (skin $skinId)")
        this.container = container
        val surface = container.surface ?: return
        borrower?.let { return it.onSurface(surface, container.width, container.height, container.dpi) }
        host.attach(surface, container.width, container.height, container.dpi)
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        Log.i(TAG, "superficie destruida")
        com.nothingmaps.feature.auto.CarDiag.log(carContext, "superficie destruida")
        this.container = null
        borrower?.let { return it.onSurface(null, 0, 0, 0) }
        host.detach()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        Log.i(TAG, "área visible: $visibleArea")
        com.nothingmaps.feature.auto.CarDiag.log(carContext, "área visible: $visibleArea")
        visible = Rect(visibleArea)
        host.setAreas(visible, stable)
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        Log.i(TAG, "área estable: $stableArea")
        com.nothingmaps.feature.auto.CarDiag.log(carContext, "área estable: $stableArea")
        stable = Rect(stableArea)
        host.setAreas(visible, stable)
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        borrower?.let { return it.onScroll(distanceX, distanceY) }
        if (scrollEvents++ % SCROLL_LOG_EVERY == 0) Log.i(TAG, "arrastre nº $scrollEvents: ($distanceX, $distanceY)")
        host.scrollBy(-distanceX, -distanceY) // el host manda lo que se ha movido la vista, no el dedo
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        if (borrower != null) return
        host.fling(velocityX, velocityY)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        if (borrower != null) return
        host.scaleBy(focusX, focusY, scaleFactor) // pellizco, y el doble toque que el host convierte en ×2
    }

    override fun onClick(x: Float, y: Float) {
        Log.i(TAG, "toque en ($x, $y)")
        borrower?.let { return it.onClick(x, y) }
        if (host.click(x, y)) return // doble toque: ya ha acercado
        if (scene !is CarMapScene.Preview) return
        val id = host.routeAt(x, y) ?: return
        Log.i(TAG, "toque en la ruta $id")
        routeClick?.invoke(id)
    }

    // ---- Interno -----------------------------------------------------------------------------------------

    private fun apply(commands: List<CarCameraCommand>) {
        for (command in commands) {
            when (command) {
                is CarCameraCommand.Follow -> host.state.follow(command.mode, command.intro)
                is CarCameraCommand.Fit -> host.fitVisible(command.bounds, command.marginDp)
                is CarCameraCommand.Center -> host.centerOn(command.target, command.zoom)
                is CarCameraCommand.FreeZoom -> host.zoomBy(command.levels)
            }
        }
    }

    /** La misma lista de pines mientras no cambien los radares (llegan con cada estado del motor, ≈1 Hz). */
    private fun radarPinsFor(radars: List<LatLng>): List<RadarPin> {
        if (radars !== radarsIn) {
            radarsIn = radars
            radarPins = radars.map(::RadarPin)
        }
        return radarPins
    }

    private fun publishFollowing() {
        _following.value = policy.following
    }

    companion object {
        private const val TAG = "NothingCar"
        private const val SCROLL_LOG_EVERY = 30

        /**
         * Mapa del coche de una `Session`: se registra como `SurfaceCallback` del `AppManager` al crearse la sesión
         * (o al momento, si ya lo está) y suelta superficie, `VirtualDisplay` y `MapView` al destruirse.
         * Llamar desde la sesión (p. ej. en `onCreateScreen`) y pasar el resultado a las pantallas.
         */
        fun create(carContext: CarContext, sessionLifecycle: Lifecycle): CarMapController {
            val controller = CarMapController(carContext, SurfaceMapHost(carContext))
            sessionLifecycle.addObserver(controller)
            return controller
        }
    }
}

/** Lo que [CarCameraPolicy] pide a la cámara, en orden. */
internal sealed interface CarCameraCommand {
    /** Seguir con [mode]; [intro] = el fundido largo de la entrada en la navegación (ruta entera → flecha). */
    data class Follow(val mode: FollowMode, val intro: Boolean = false) : CarCameraCommand

    /** Encajar [bounds] en el área visible, norte arriba (deja de seguir). */
    data class Fit(val bounds: BoundingBox, val marginDp: Int) : CarCameraCommand

    /** Un solo punto (vista previa sin rutas todavía): centrar a [zoom] sin seguir. */
    data class Center(val target: LatLng, val zoom: Double) : CarCameraCommand

    /** Zoom libre de [levels] niveles alrededor del centro del área estable (suelta el seguimiento). */
    data class FreeZoom(val levels: Double) : CarCameraCommand
}

/**
 * Política de cámara del coche, pura (tests JVM): qué hacer con cada escena, botón y gesto, y si el mapa está en su
 * encuadre automático ([following]; false = la tira muestra «Recentrar»).
 *  - Inicio: `NorteArriba(16 + ajuste)`; +/− mientras sigue cambian el ajuste (z10…z19) sin dejar de seguir.
 *  - Vista previa: encaja rutas y destino al entrar y cuando llegan rutas nuevas; cambiar solo los roles (elegir la
 *    otra ruta) no mueve la cámara. +/− hacen zoom libre (y entonces «Recentrar» vuelve a encajar).
 *  - Navegación: `NavCamera.followFor(modo, velocidad)` + ajuste manual ±2 como `NavigationViewModel`; al entrar,
 *    la ruta entera con el margen de entrada del móvil y de ahí a la flecha con el fundido largo. Una ruta recalculada
 *    no repite la entrada.
 *  - Recentrar: vuelve al encuadre automático de la escena y quita el ajuste de zoom (como el móvil).
 */
internal class CarCameraPolicy {
    var following: Boolean = true
        private set

    private var scene: CarMapScene? = null
    private var zoomOffset = 0.0
    private var previewKey: PreviewKey? = null

    fun onScene(next: CarMapScene): List<CarCameraCommand> {
        val previous = scene
        scene = next
        val entering = previous == null || previous::class != next::class
        if (entering) {
            zoomOffset = 0.0
            following = true
        }
        return when (next) {
            is CarMapScene.Explore -> if (following) listOf(CarCameraCommand.Follow(exploreMode())) else emptyList()
            is CarMapScene.Preview -> {
                val key = PreviewKey(next.destination, next.routes.map { it.geometry }.toSet())
                if (entering || key != previewKey) {
                    previewKey = key
                    following = true
                    listOf(previewCamera(next))
                } else {
                    emptyList()
                }
            }
            is CarMapScene.Navigation -> when {
                entering -> listOfNotNull(
                    boundsOf(next.route.geometry)?.let { CarCameraCommand.Fit(it, ENTRY_FIT_MARGIN_DP) },
                    CarCameraCommand.Follow(navigationMode(next), intro = true),
                )
                following -> listOf(CarCameraCommand.Follow(navigationMode(next)))
                else -> emptyList()
            }
        }.also { if (next !is CarMapScene.Preview) previewKey = null }
    }

    fun onAction(action: CarMapAction): List<CarCameraCommand> {
        val current = scene ?: return emptyList()
        return when (action) {
            CarMapAction.ZOOM_IN, CarMapAction.ZOOM_OUT -> {
                val step = if (action == CarMapAction.ZOOM_IN) ZOOM_STEP else -ZOOM_STEP
                when {
                    following && current is CarMapScene.Explore -> {
                        zoomOffset = (zoomOffset + step).coerceIn(EXPLORE_MIN_OFFSET, EXPLORE_MAX_OFFSET)
                        listOf(CarCameraCommand.Follow(exploreMode()))
                    }
                    following && current is CarMapScene.Navigation -> {
                        zoomOffset = (zoomOffset + step).coerceIn(-MAX_NAV_OFFSET, MAX_NAV_OFFSET)
                        listOf(CarCameraCommand.Follow(navigationMode(current)))
                    }
                    else -> {
                        following = false
                        listOf(CarCameraCommand.FreeZoom(step))
                    }
                }
            }
            CarMapAction.RECENTER -> {
                following = true
                zoomOffset = 0.0
                when (current) {
                    is CarMapScene.Explore -> listOf(CarCameraCommand.Follow(exploreMode()))
                    is CarMapScene.Preview -> listOf(previewCamera(current))
                    is CarMapScene.Navigation -> listOf(CarCameraCommand.Follow(navigationMode(current)))
                }
            }
        }
    }

    /** Pan, lanzamiento, pellizco, doble toque o zoom libre: el mapa ya no está en su encuadre automático. */
    fun onUserGesture() {
        following = false
    }

    private fun exploreMode() = FollowMode.NorteArriba(EXPLORE_ZOOM + zoomOffset)

    private fun navigationMode(scene: CarMapScene.Navigation): FollowMode.RumboArriba {
        val base = NavCamera.followFor(scene.route.mode, scene.speedKmh)
        return base.copy(zoom = base.zoom + zoomOffset)
    }

    private fun previewCamera(scene: CarMapScene.Preview): CarCameraCommand {
        val points = scene.routes.flatMap(RouteDisplay::geometry) + scene.destination
        val bounds = boundsOf(points) ?: return CarCameraCommand.Center(scene.destination, PREVIEW_POINT_ZOOM)
        return CarCameraCommand.Fit(bounds, PREVIEW_FIT_MARGIN_DP)
    }

    /** Rutas y destino de una vista previa: si no cambian, no se vuelve a encuadrar (los roles no cuentan). */
    private data class PreviewKey(val destination: LatLng, val geometries: Set<List<LatLng>>)

    internal companion object {
        const val EXPLORE_ZOOM = 16.0
        const val EXPLORE_MIN_OFFSET = -6.0 // z10
        const val EXPLORE_MAX_OFFSET = 3.0 // z19
        const val MAX_NAV_OFFSET = 2.0 // NavigationViewModel.MAX_ZOOM_OVERRIDE
        const val ZOOM_STEP = 1.0
        const val PREVIEW_POINT_ZOOM = 15.0

        /** Margen de la vista de la ruta entera con la que entra la navegación (`NavigationScreen.ENTRY_FIT_MARGIN_DP`). */
        const val ENTRY_FIT_MARGIN_DP = 48

        /** Margen de las rutas encajadas en la vista previa (el del planificador del móvil). */
        const val PREVIEW_FIT_MARGIN_DP = 36

        /** Rectángulo de [points]; null si no hay o son todos el mismo punto (no hay nada que encajar). */
        fun boundsOf(points: List<LatLng>): BoundingBox? {
            if (points.isEmpty()) return null
            var south = points[0].lat
            var north = south
            var west = points[0].lon
            var east = west
            for (p in points) {
                if (p.lat < south) south = p.lat
                if (p.lat > north) north = p.lat
                if (p.lon < west) west = p.lon
                if (p.lon > east) east = p.lon
            }
            if (north - south < MIN_SPAN_DEG && east - west < MIN_SPAN_DEG) return null
            return BoundingBox(south = south, west = west, north = north, east = east)
        }

        private const val MIN_SPAN_DEG = 1e-5 // ~1 m
    }
}
