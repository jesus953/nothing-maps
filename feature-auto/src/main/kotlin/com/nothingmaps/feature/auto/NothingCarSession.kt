package com.nothingmaps.feature.auto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.nothingmaps.core.model.LocationSimulation
import android.content.pm.ApplicationInfo
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.navigation.NavigationManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import android.util.Log
import androidx.car.app.CarContext
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.feature.auto.preview.CarRoutePreviewScreen
import com.nothingmaps.feature.auto.search.CarSearchScreen
import com.nothingmaps.feature.auto.home.CarHomeScreen
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapController
import com.nothingmaps.feature.auto.navigation.CarNavigationCoordinator
import com.nothingmaps.feature.auto.navigation.CarNavigationScreen
import com.nothingmaps.feature.auto.permission.CarPermissionScreen
import com.nothingmaps.feature.auto.voice.CarVoiceScreen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Sesión del coche (plan-auto.md §2.4, T9.6). Pila de pantallas:
 * ```
 * [Permiso]  si no hay permiso de ubicación (encima de Inicio; se quita sola al concederlo)
 * Inicio     raíz
 *   └─ Buscar → Vista previa            (ui-compose)
 *        └─ Navegación                  popToRoot + push: la pone ESTA sesión al ver el motor navegando
 * ```
 * - Un solo mapa por sesión ([CarMapController], T9.5) para todas las pantallas.
 * - **Coherencia móvil↔coche** (D-31): el motor y la sesión de navegación son los singletons del proceso. Cuando el
 *   motor empieza a navegar (Iniciar en el coche o en el móvil, o al conectar con una navegación en curso) la sesión
 *   muestra Navegación; la vista previa solo tiene que llamar a `deps.session.start(route)`. Al terminar (Salir,
 *   Cerrar tras llegar, parada desde el móvil o `onStopNavigation`) la propia pantalla vuelve a Inicio. Desconectar el
 *   coche no para la navegación del móvil.
 * - [CarNavigationCoordinator]: `NavigationManager` (clúster/HUD, AUTO_DRIVE, parada desde el coche, D-37).
 * - «Ok Google, navega a … con Nothing Maps» (`CarContext.ACTION_NAVIGATE` con un `geo:`, al abrir o con la app ya
 *   abierta): vista previa del sitio con la cuenta atrás de «Ir directo» ([NavigateRequest], [CarDestinationResolver]);
 *   si no se encuentra, Buscar con el texto puesto.
 */
class NothingCarSession(private val deps: CarDeps) : Session() {

    private val carMap: CarMap = CarMapController.create(carContext, lifecycle).also { map ->
        // Skin del mapa elegida en ajustes (móvil o coche): se aplica al abrir y cada vez que cambia.
        lifecycleScope.launch { deps.prefs.mapSkin.collect { map.setSkin(it) } }
        lifecycleScope.launch { deps.prefs.skinRouteMission.collect { map.setRouteMission(it) } }
        lifecycleScope.launch {
            kotlinx.coroutines.flow.combine(deps.prefs.skinHour, deps.prefs.skinWeather) { h, w -> h to w }
                .collect { (h, w) -> map.setSkinDynamics(h, w) }
        }
    }
    private var coordinator: CarNavigationCoordinator? = null
    private var watching = false
    private val debuggable get() = carContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /**
     * Solo depuración, para probar en el DHU desde el PC:
     * - desvío simulado (con AUTO_DRIVE en marcha): `adb shell am broadcast -a com.nothingmaps.car.DETOUR [--ef m 80] [--ef s 12]`;
     * - lo mismo que «navega a … con Nothing Maps»: `adb shell am broadcast -a com.nothingmaps.car.NAVIGATE --es geo "geo:0,0?q=Toledo"`.
     */
    private val detourReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_DEBUG_SKIN) {
                // Skins por adb (solo depuración): `am broadcast -a com.nothingmaps.car.SKIN [--es skin minimap]
                // [--ef hora 23] [--es clima rain] [--ez mision false] [--ez demo true]`. hora < 0 = automática.
                lifecycleScope.launch {
                    intent.getStringExtra("skin")?.let { deps.prefs.setMapSkin(it) }
                    if (intent.hasExtra("hora")) deps.prefs.setSkinHour(intent.getFloatExtra("hora", -1f))
                    intent.getStringExtra("clima")?.let { deps.prefs.setSkinWeather(it) }
                    if (intent.hasExtra("mision")) deps.prefs.setSkinRouteMission(intent.getBooleanExtra("mision", true))
                    if (intent.getBooleanExtra("demo", false)) {
                        screenManager.push(com.nothingmaps.feature.auto.demo.CarSkinDemoScreen(carContext, deps, carMap))
                    }
                }
                return
            }
            if (intent.action == ACTION_DEBUG_NAVIGATE) {
                val geo = intent.getStringExtra("geo") ?: return
                handleNavigate(Intent(CarContext.ACTION_NAVIGATE, android.net.Uri.parse(geo)))
                return
            }
            val meters = intent.getFloatExtra("m", LocationSimulation.DEFAULT_DEVIATION_M.toFloat()).toDouble()
            val seconds = intent.getFloatExtra("s", LocationSimulation.DEFAULT_DEVIATION_S.toFloat()).toDouble()
            Log.i(TAG, "desvío simulado: $meters m durante $seconds s → ${deps.simulation.injectDeviation(meters, seconds)}")
        }
    }
    private var lastNavigate: String? = null
    private var lastNavigateMs = 0L

    /** Micro de la tira de Navegación (búsqueda por voz del coche, boceto F10-D): abre [CarVoiceScreen]. */
    private val voiceSearch: (() -> Unit)? = { screenManager.push(CarVoiceScreen(carContext, deps, carMap)) }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                // Cualquier error no capturado con el coche conectado queda en coche.txt antes de que la app caiga.
                val previous = Thread.getDefaultUncaughtExceptionHandler()
                if (previous !is CarCrashLogger) {
                    Thread.setDefaultUncaughtExceptionHandler(CarCrashLogger(carContext.applicationContext, previous))
                }
                CarDiag.log(carContext, "sesión: creada (API del coche ${carContext.carAppApiLevel}, modo oscuro ${carContext.isDarkMode})")
                CarSessionHolder.carContext = carContext
                deps.carConnection.setConnected(true)
                coordinator = CarNavigationCoordinator(
                    navigationManager = carContext.getCarService(NavigationManager::class.java),
                    engine = deps.engine,
                    session = deps.session,
                    simulation = deps.simulation,
                    location = deps.location,
                    debug = carContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
                    callbackExecutor = ContextCompat.getMainExecutor(carContext),
                ).also { it.start(lifecycleScope) }
                if (debuggable) {
                    ContextCompat.registerReceiver(
                        carContext, detourReceiver, IntentFilter(ACTION_DETOUR).apply { addAction(ACTION_DEBUG_NAVIGATE); addAction(ACTION_DEBUG_SKIN) }, ContextCompat.RECEIVER_EXPORTED,
                    )
                }
            }

            override fun onStart(owner: LifecycleOwner) = CarDiag.log(carContext, "sesión: visible")

            override fun onStop(owner: LifecycleOwner) = CarDiag.log(carContext, "sesión: oculta")

            override fun onDestroy(owner: LifecycleOwner) {
                CarDiag.log(carContext, "sesión: destruida")
                if (CarSessionHolder.carContext === carContext) CarSessionHolder.carContext = null
                if (debuggable) runCatching { carContext.unregisterReceiver(detourReceiver) }
                deps.carConnection.setConnected(false)
                coordinator?.stop()
                coordinator = null
                owner.lifecycle.removeObserver(this)
            }
        })
    }

    override fun onCreateScreen(intent: Intent): Screen {
        val home = CarHomeScreen(carContext, deps, carMap)
        watchNavigation()
        if (deps.location.hasPermission()) {
            // La pila tiene que existir antes de empujar la vista previa encima.
            screenManager.push(home)
            handleNavigate(intent)
            return screenManager.top
        }
        // El permiso va encima de Inicio: lo que devuelve onCreateScreen se apila sobre lo ya empujado.
        screenManager.push(home)
        return CarPermissionScreen(carContext, deps.location) {
            screenManager.popToRoot()
            if (isNavigating()) showNavigation()
        }
    }

    override fun onNewIntent(intent: Intent) {
        handleNavigate(intent)
    }

    /** «Navega a …» del Asistente: vista previa con cuenta atrás, o Buscar con el texto si no se encuentra el sitio. */
    private fun handleNavigate(intent: Intent) {
        if (intent.action != CarContext.ACTION_NAVIGATE) return
        val request = NavigateRequest.parse(intent.dataString)
        Log.i(TAG, "navegar a ${intent.dataString} → $request")
        if (request == null || !deps.location.hasPermission()) return
        // Gemini manda la misma petición dos veces seguidas (DHU 8-oct): la segunda no abre otra vista previa.
        val now = android.os.SystemClock.uptimeMillis()
        if (intent.dataString == lastNavigate && now - lastNavigateMs < REPEAT_MS) return
        lastNavigate = intent.dataString
        lastNavigateMs = now
        lifecycleScope.launch {
            val place = when (request) {
                is NavigateRequest.Point -> Place(
                    id = "geo:%.5f,%.5f".format(java.util.Locale.ROOT, request.lat, request.lon),
                    name = request.label ?: carContext.getString(R.string.car_destino),
                    position = LatLng(request.lat, request.lon),
                    kind = PlaceKind.DIRECCION,
                )
                is NavigateRequest.Query -> CarDestinationResolver(deps.geocoder, deps.location, deps.savedPlaces).resolve(request.text)
            }
            if (place == null) {
                val text = (request as NavigateRequest.Query).text
                screenManager.push(CarSearchScreen(carContext, deps, carMap, initialQuery = text))
                return@launch
            }
            deps.placeCache.put(place)
            screenManager.push(
                CarRoutePreviewScreen(
                    carContext, deps, carMap, place.id, place.name, place.position.lat, place.position.lon, autoStart = true,
                ),
            )
        }
    }

    /**
     * Sigue al motor: al empezar a navegar (aquí o en el móvil), a la pantalla de Navegación; también si, navegando
     * ya, se empieza otra ruta desde una vista previa («navega a …» en mitad de un viaje). Un recálculo cambia la ruta
     * con Navegación arriba y no hace nada.
     */
    private fun watchNavigation() {
        if (watching) return
        watching = true
        lifecycleScope.launch {
            deps.engine.state
                .map { (it.phase != NavPhase.INACTIVA) to it.route?.id }
                .distinctUntilChanged()
                .collect { (active, _) -> if (active) showNavigation() }
        }
    }

    private val screenManager: ScreenManager get() = carContext.getCarService(ScreenManager::class.java)

    private fun isNavigating(): Boolean = deps.engine.state.value.phase != NavPhase.INACTIVA

    private fun showNavigation() {
        if (!deps.location.hasPermission()) return // primero el permiso; al concederlo se vuelve a mirar
        val top = screenManager.top
        if (top is CarNavigationScreen && !top.finished) return
        screenManager.popToRoot()
        screenManager.push(CarNavigationScreen(carContext, deps, carMap, onVoiceSearch = voiceSearch))
    }

    private companion object {
        const val TAG = "NothingCar"
        const val REPEAT_MS = 5_000L
        const val ACTION_DETOUR = "com.nothingmaps.car.DETOUR"
        const val ACTION_DEBUG_NAVIGATE = "com.nothingmaps.car.NAVIGATE"
        const val ACTION_DEBUG_SKIN = "com.nothingmaps.car.SKIN"
    }
}
