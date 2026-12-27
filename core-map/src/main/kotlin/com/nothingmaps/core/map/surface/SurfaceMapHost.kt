package com.nothingmaps.core.map.surface

import android.app.Presentation
import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.graphics.toArgb
import com.nothingmaps.core.map.ALT_ROUTE_LAYERS
import com.nothingmaps.core.map.AccentStyle
import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.MapDebugLog
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.MapScene
import com.nothingmaps.core.map.NothingMapState
import com.nothingmaps.core.map.PaddingPx
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.nothingStyleBuilder
import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.ui.theme.NColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * El mapa de Nothing Maps pintado en una `Surface` ajena (la del coche, D-29), sin Compose y sin depender de la Car
 * App Library: un `VirtualDisplay` del tamaño y los dpi de la superficie, una `Presentation` en él y dentro un
 * `MapView` (TextureView) con el mismo estilo, sprites, glifos, rutas (§5), marcadores (§7.3) y cámara que el móvil,
 * todo a través de [state] (la misma [NothingMapState] del móvil).
 *
 * Todo en el hilo principal (los `SurfaceCallback` del coche ya llegan en él). La superficie puede ir y venir con la
 * sesión viva: [attach]/[detach] crean y destruyen el `MapView`; la escena ([render]) y el ciclo de vida
 * ([onStart]…[onStop]) se recuerdan y se aplican al siguiente `MapView`.
 *
 * `pixelRatio` = dpi/160 (no el 3 fijo del móvil): a 160 dpi carga el sprite @1x y los textos miden lo que dice §6.
 *
 * Encima del mapa, en la misma `Presentation`, una capa propia ([SpeedOverlayView]) con el velocímetro y la señal de
 * límite (boceto F10-C: en el coche los pintamos nosotros, dentro del área estable): [setSpeed].
 */
class SurfaceMapHost(context: Context) {

    private val context: Context = context

    /** Cámara, seguimiento, rutas y marcadores: la misma clase del móvil. */
    val state: NothingMapState = NothingMapState()

    /** Se llama tras cada gesto del usuario sobre la superficie (pan, fling, escala): el seguimiento ya se ha soltado. */
    var onUserGesture: (() -> Unit)? = null

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var speedOverlay: SpeedOverlayView? = null
    private var speed: SpeedReadout? = null
    private var banner: SurfaceBanner? = null
    private var panelLayer: SurfacePanelLayer? = null
    private var panel: SurfacePanel? = null
    private var rootView: FrameLayout? = null
    private var skinLayer: SurfaceSkinLayer? = null
    private var skinView: android.view.View? = null
    private var navLayer: SkinNavLayer? = null
    private var skinCards = false
    private var skinMapSlow = false
    private var skinAccent = 0xFFFF5FAE.toInt()
    private val skinPump = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val layer = skinLayer ?: return
            if (skinView == null) return
            state.map?.cameraPosition?.let { c ->
                val target = c.target
                if (target != null) {
                    val p = c.padding
                    val ox = if (p != null && p.size == 4) ((p[0] - p[2]) / 2.0).toFloat() else 0f
                    val oy = if (p != null && p.size == 4) ((p[1] - p[3]) / 2.0).toFloat() else 0f
                    val following = state.followMode != FollowMode.Ninguno
                    val flat = activeFit != null && !following
                    // Siguiendo, la cámara la mueve nuestro bucle y el mapa tapado puede ir a 2 fps; con el usuario
                    // moviéndolo, sus inercias y zooms animados avanzan al pintar: vuelve a 60.
                    // Si el motor de la skin ha muerto, el mapa de debajo es el que se ve: no se frena.
                    val slow = following && !layer.isDead
                    if (slow != skinMapSlow) {
                        skinMapSlow = slow
                        mapView?.setMaximumFps(if (slow) SKIN_MAP_FPS else MAX_FPS)
                    }
                    val st = stableArea
                    val areaOy = if (st != null && !st.isEmpty && heightPx > 0) (st.top - (heightPx - st.bottom)) / 2f else 0f
                    layer.onCamera(SkinCamera(target.latitude, target.longitude, c.zoom, c.bearing, flat, following, ox, oy, areaOy))
                }
            }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private var densityDpi = 0
    private var widthPx = 0
    private var heightPx = 0

    private var started = false
    private var resumed = false

    private var routes: List<RouteDisplay> = emptyList()
    private var markers: MapMarkers = MapMarkers()
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    private var lastCamera: CameraPosition? = null
    private var styleAccent = NO_ACCENT // acento con el que se cargó el estilo del MapView actual
    private var activeFit: Fit? = null // encuadre vigente (nadie ha movido el mapa desde entonces): se rehace con el área
    private var rawFramesLogged = 0

    private val frameStats = FrameStats()
    private val encodeStats = FrameStats()
    private val doubleTap = DoubleTapDetector(timeoutMs = 300L)
    private val handler = Handler(Looper.getMainLooper())
    private val inertia = ScrollInertia(windowMs = INERTIA_WINDOW_MS)
    private var inertiaRunning = false
    private val inertiaRelease = Runnable {
        val velocity = inertia.velocityPxPerS()
        inertia.clear()
        if (velocity != null) {
            MapDebugLog.trace("inercia coche: (${velocity.first.roundToInt()}, ${velocity.second.roundToInt()}) px/s")
            fling(velocity.first, velocity.second)
        }
    }
    private var lastTapZoomAtMs = Long.MIN_VALUE / 2

    // ---- Superficie --------------------------------------------------------------------------------------

    /**
     * Pinta en [surface] (w×h px a [densityDpi]). Si ya hay un mapa con la misma densidad solo se redimensiona el
     * `VirtualDisplay` y se le pasa la superficie nueva; si cambia la densidad, se recrea todo.
     */
    fun attach(surface: Surface, widthPx: Int, heightPx: Int, densityDpi: Int) {
        val current = virtualDisplay
        if (current != null && densityDpi == this.densityDpi) {
            this.widthPx = widthPx
            this.heightPx = heightPx
            current.resize(widthPx, heightPx, densityDpi)
            current.surface = surface
            pushScene()
            MapDebugLog.trace("superficie coche: ${widthPx}x$heightPx @$densityDpi dpi (redimensionada)")
            return
        }
        if (current != null) detach()

        this.widthPx = widthPx
        this.heightPx = heightPx
        this.densityDpi = densityDpi
        com.nothingmaps.core.map.MapHttp.install(context.applicationContext)
        MapDebugLog.install(context)

        val displayManager = context.getSystemService(DisplayManager::class.java)
        val display = displayManager.createVirtualDisplay(
            DISPLAY_NAME, widthPx, heightPx, densityDpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        virtualDisplay = display

        val background = NColors.g14.toArgb()
        val shown = Presentation(context, display.display)
        shown.window?.setBackgroundDrawable(ColorDrawable(background))
        presentation = shown

        val options = MapLibreMapOptions.createFromAttributes(shown.context)
            .pixelRatio(densityDpi / DENSITY_BASE)
            .textureMode(true)
            .foregroundLoadColor(background)
        val view = MapView(shown.context, options)
        mapView = view
        val overlay = SpeedOverlayView(shown.context, densityDpi / DENSITY_BASE)
        speedOverlay = overlay
        overlay.show(speed)
        overlay.showBanner(banner)
        applyOverlayArea()
        frameStats.reset()
        encodeStats.reset()
        rawFramesLogged = 0
        view.addOnDidFailLoadingMapListener { message -> MapDebugLog.add("FALLO coche: $message") }
        view.addOnDidFinishRenderingFrameListener { fully, encoding, rendering -> onFrameRendered(fully, encoding, rendering) }
        view.onCreate(null)
        if (MAX_FPS > 0) view.setMaximumFps(MAX_FPS)
        view.getMapAsync { map ->
            if (mapView !== view) return@getMapAsync // se soltó la superficie antes de que el mapa estuviera listo
            state.attach(map, view)
            // Sin seguimiento, la superficie nueva vuelve a la cámara que se veía (volver al coche, cambiar de tamaño).
            lastCamera?.takeIf { state.followMode == FollowMode.Ninguno }?.let(state::placeCamera)
            map.uiSettings.setLogoEnabled(false)
            map.uiSettings.setAttributionEnabled(false)
            map.uiSettings.setCompassEnabled(false) // brújula de MapLibre fuera: el coche no la usa (§3, sin rojo/rosa suyo)
            loadStyle(map, view)
        }
        val root = FrameLayout(shown.context)
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootView = root
        installSkinView()
        panelLayer = SurfacePanelLayer(shown.context, root, densityDpi / DENSITY_BASE, ::onPanelLayout).also {
            it.show(panel)
        }
        navLayer = SkinNavLayer(shown.context, root, densityDpi / DENSITY_BASE).also { it.setAccent(skinAccent) }
        showPanel()
        applyOverlayArea()
        shown.setContentView(root)
        shown.show()
        if (started) view.onStart()
        if (resumed) view.onResume()
        pushScene()
        MapDebugLog.trace("crear MapView (coche) ${widthPx}x$heightPx @$densityDpi dpi")
    }

    /** Presentation.dismiss + MapView.onStop/onDestroy + VirtualDisplay.release. La escena se conserva. */
    fun detach() {
        handler.removeCallbacks(inertiaRelease)
        inertia.clear()
        inertiaRunning = false
        val view = mapView
        if (view != null) {
            lastCamera = state.map?.cameraPosition
            state.detach()
            if (resumed) view.onPause()
            if (started) view.onStop()
            view.onDestroy()
            logFrameSummary("sesión")
        }
        removeSkinView()
        rootView = null
        mapView = null
        speedOverlay = null
        navLayer?.destroy()
        navLayer = null
        panelLayer?.destroy()
        panelLayer = null
        styleAccent = NO_ACCENT
        presentation?.dismiss()
        presentation = null
        virtualDisplay?.release()
        virtualDisplay = null
        densityDpi = 0
        if (view != null) MapDebugLog.trace("destruir MapView (coche)")
    }

    // ---- Ciclo de vida (Session.lifecycle) ---------------------------------------------------------------

    fun onStart() {
        started = true
        mapView?.onStart()
    }

    fun onResume() {
        resumed = true
        mapView?.onResume()
    }

    fun onPause() {
        resumed = false
        mapView?.onPause()
    }

    fun onStop() {
        started = false
        mapView?.onStop()
    }

    // ---- Escena y cámara ---------------------------------------------------------------------------------

    /**
     * Áreas del host en píxeles de la superficie. El foco de la cámara (70 % de alto en navegación, centrado en X) se
     * calcula sobre el área **estable** (no salta cuando el host muestra u oculta tiras); los encuadres usan la visible.
     */
    fun setAreas(visible: Rect?, stable: Rect?) {
        val visibleChanged = visible != visibleArea
        visibleArea = visible?.let(::Rect)
        stableArea = stable?.let(::Rect)
        applyOverlayArea()
        pushScene()
        // El host da las áreas después de la superficie y las cambia al mostrar u ocultar tiras: un encuadre que nadie
        // ha tocado se rehace en el área nueva (si no, la vista previa dejaba rutas debajo de la lista).
        val fit = activeFit
        if (visibleChanged && fit != null && state.followMode == FollowMode.Ninguno) applyFit(fit)
    }

    /**
     * Velocímetro y señal de límite abajo a la izquierda del área estable (boceto F10-C); [speedKmh] null = no se
     * pinta nada (como el móvil, que lo enseña solo con velocidad). Rojo si [speedKmh] supera [limitKmh].
     */
    fun setSpeed(speedKmh: Int?, limitKmh: Int?) {
        speed = speedKmh?.let { SpeedReadout(it, limitKmh) }
        speedOverlay?.show(speed.takeUnless { skinCards }) // el prototipo de la skin Minimapa no lleva velocímetro
    }

    /**
     * Estilo de las tarjetas: con [minimap] la navegación usa las del prototipo de la skin Minimapa (maniobra, «luego»
     * y llegada, sin velocímetro y sin desplazar el mapa); [accentArgb] = color de la ruta (barra de la tarjeta).
     */
    fun setSkinCards(minimap: Boolean, accentArgb: Int) {
        skinAccent = accentArgb
        navLayer?.setAccent(accentArgb)
        if (minimap == skinCards) return
        skinCards = minimap
        showPanel()
        speedOverlay?.show(speed.takeUnless { skinCards })
        applyOverlayArea()
        pushScene()
    }

    /** Reparte la tarjeta vigente entre la capa de siempre y la de la skin. */
    private fun showPanel() {
        val p = panel
        val skinNav = skinCards && p is SurfacePanel.Navigation
        navLayer?.show(if (skinNav) p as SurfacePanel.Navigation else null)
        panelLayer?.show(if (skinNav) null else p)
    }

    /** Píldora con barra arriba del área estable (aviso de radar propio, cuenta atrás de «Ir directo»); null = nada. */
    fun setBanner(banner: SurfaceBanner?) {
        this.banner = banner
        speedOverlay?.showBanner(banner)
    }

    /**
     * Tarjeta propia arriba a la izquierda ([SurfacePanel]); null = ninguna. Mientras haya una, los encuadres dejan
     * las rutas a su derecha y la píldora se centra en el hueco que queda.
     */
    fun setPanel(next: SurfacePanel?) {
        val toggled = (next == null) != (panel == null)
        panel = next
        showPanel()
        if (toggled) {
            applyOverlayArea()
            pushScene()
            activeFit?.takeIf { state.followMode == FollowMode.Ninguno }?.let(::applyFit)
        }
    }

    /**
     * Skin del motor propio encima del mapa de MapLibre (null = la skin Nothing de siempre). La capa copia en cada
     * fotograma la cámara de MapLibre, así seguimiento, encuadres, gestos y tarjetas siguen siendo los mismos.
     */
    fun setSkinLayer(layer: SurfaceSkinLayer?) {
        if (layer === skinLayer) return
        removeSkinView()
        skinLayer?.destroy()
        skinLayer = layer
        layer?.onScene(routes, markers)
        installSkinView()
    }

    private fun installSkinView() {
        val root = rootView ?: return
        val layer = skinLayer ?: return
        if (skinView != null) return
        val view = layer.createView(root.context, densityDpi / DENSITY_BASE)
        skinView = view
        // Justo encima del MapView (índice 0) y debajo del velocímetro y las tarjetas.
        root.addView(view, 1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // El mapa de MapLibre queda tapado: no tiene sentido que siga pintando a 60 fps (sus etiquetas y edificios se
        // llevaban media GPU y tiraban los fps de la skin en las zonas con mucho detalle). Su cámara sigue viva: se
        // mueve en el hilo principal y aquí solo se lee.
        skinMapSlow = false
        android.view.Choreographer.getInstance().postFrameCallback(skinPump)
    }

    private fun removeSkinView() {
        android.view.Choreographer.getInstance().removeFrameCallback(skinPump)
        val view = skinView ?: return
        skinView = null
        rootView?.removeView(view)
        mapView?.setMaximumFps(if (MAX_FPS > 0) MAX_FPS else 60)
    }

    /** Rutas y marcadores a pintar. Se re-aplican solos tras cada carga de estilo (mapa nuevo o superficie nueva). */
    fun render(routes: List<RouteDisplay>, markers: MapMarkers) {
        this.routes = routes
        this.markers = markers
        skinLayer?.onScene(routes, markers)
        pushScene()
    }

    /**
     * Encaja [bounds] en el área visible con [marginDp] de margen, norte arriba y sin inclinación (vista previa,
     * entrada en la navegación). Deja de seguir. Sin mapa todavía, queda pendiente (la aplica [state] en cuanto lo hay,
     * antes que el seguimiento).
     */
    fun fitVisible(bounds: BoundingBox, marginDp: Int = FIT_MARGIN_DP) {
        val fit = Fit(bounds, marginDp)
        activeFit = fit
        applyFit(fit)
    }

    /** Centra [target] a [zoom] (vista previa sin rutas todavía), norte arriba y sin seguir. */
    fun centerOn(target: LatLng, zoom: Double) {
        activeFit = null
        state.follow(FollowMode.Ninguno)
        state.moveTo(target, zoom, animate = false)
    }

    // ---- Gestos (SurfaceCallback) ------------------------------------------------------------------------

    /** Desplaza el contenido [dxPx]/[dyPx] píxeles (el `onScroll(dx, dy)` del coche llega como `scrollBy(-dx, -dy)`). */
    fun scrollBy(dxPx: Float, dyPx: Float) {
        // Con una lista en pantalla (Buscar), el arrastre la desplaza a ella y el mapa se queda quieto.
        if (panelLayer?.scroll(-dyPx) == true) return
        val map = state.map ?: return
        releaseFollow()
        if (inertiaRunning) {
            map.cancelTransitions()
            inertiaRunning = false
        }
        val k = skinScrollScale(map)
        if (!inertia.hasSamples) MapDebugLog.trace("arrastre coche: escala ${k[0]} × ${k[1]} (zoom ${map.cameraPosition.zoom})")
        map.scrollBy(dxPx * k[0], dyPx * k[1])
        // Android Auto no manda `onFling` en pantallas táctiles fuera del modo PAN: la inercia se calcula aquí con la
        // velocidad de los últimos arrastres y se lanza cuando dejan de llegar (el dedo se ha levantado).
        inertia.add(dxPx, dyPx, SystemClock.uptimeMillis())
        handler.removeCallbacks(inertiaRelease)
        handler.postDelayed(inertiaRelease, INERTIA_RELEASE_MS)
    }

    /** Lanzamiento con la velocidad del dedo (px/s): mismo desplazamiento y duración que el gesto del `MapView`. */
    fun fling(vxPx: Float, vyPx: Float) {
        if (panelLayer?.hasList == true) return
        handler.removeCallbacks(inertiaRelease) // el del host manda: no se lanza también el calculado
        inertia.clear()
        val map = state.map ?: return
        val ratio = densityDpi / DENSITY_BASE
        val speed = hypot(vxPx / ratio, vyPx / ratio)
        if (speed < FLING_MIN_SPEED) return
        releaseFollow()
        val tilt = map.cameraPosition.tilt
        val tiltFactor = 1.5 + if (tilt != 0.0) tilt / 10.0 else 0.0
        val durationMs = (speed / 7.0 / tiltFactor + FLING_BASE_MS).toLong()
        val k = skinScrollScale(map)
        map.scrollBy((vxPx / tiltFactor / ratio).toFloat() * k[0], (vyPx / tiltFactor / ratio).toFloat() * k[1], durationMs)
        inertiaRunning = true
    }

    /**
     * Con una skin encima, el dedo arrastra lo que se VE (la cámara de la skin, mucho más cerca e inclinada), no el
     * mapa de MapLibre que hay debajo: se escala el desplazamiento para que el suelo siga al dedo. Sin skin, 1:1.
     */
    private fun skinScrollScale(map: org.maplibre.android.maps.MapLibreMap): FloatArray {
        val ground = skinLayer?.takeIf { skinView != null }?.groundPerPixel(heightPx) ?: return SCROLL_ONE
        val cam = map.cameraPosition
        val lat = cam.target?.latitude ?: return SCROLL_ONE
        // Metros por píxel del mapa de MapLibre a su zoom (teselas de 512 px lógicos).
        val mapMpp = 40_075_016.686 * kotlin.math.cos(Math.toRadians(lat)) / (512.0 * Math.pow(2.0, cam.zoom)) / (densityDpi / DENSITY_BASE)
        if (mapMpp <= 0.0) return SCROLL_ONE
        scrollScale[0] = (ground[0] / mapMpp).toFloat()
        scrollScale[1] = (ground[1] / mapMpp).toFloat()
        return scrollScale
    }

    private val scrollScale = FloatArray(2)

    /** Zoom de pellizco/doble toque alrededor de ([focusX], [focusY]); foco negativo = centro del área estable. */
    fun scaleBy(focusX: Float, focusY: Float, factor: Float) {
        if (factor <= 0f) return
        val amount = ln(factor.toDouble()) / ln(2.0)
        // Un pellizco llega en muchos pasos pequeños (se aplican tal cual, siguiendo al dedo); un salto de ×2 de golpe es el
        // doble toque que el host convierte en `onScale(2)` en el punto tocado: se anima como el doble toque del móvil.
        if (abs(abs(amount) - 1.0) > TAP_ZOOM_TOLERANCE) {
            zoomBy(amount, focusX, focusY, durationMs = 0L)
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastTapZoomAtMs < TAP_ZOOM_DEDUP_MS) return // el mismo doble toque ya llegó como dos `onClick`
        lastTapZoomAtMs = now
        zoomBy(amount, focusX, focusY, DOUBLE_TAP_ZOOM_MS)
    }

    /** Botones +/−: zoom animado de [amount] niveles alrededor del centro del área estable. */
    fun zoomBy(amount: Double, focusX: Float = -1f, focusY: Float = -1f, durationMs: Long = BUTTON_ZOOM_MS) {
        val map = state.map ?: return
        releaseFollow()
        val focus = if (focusX >= 0f && focusY >= 0f) PointF(focusX, focusY) else stableCenter()
        map.setZoom(map.cameraPosition.zoom + amount, focus, durationMs)
    }

    /**
     * Toque en la superficie (`SurfaceCallback.onClick`, API de coche 5). Dos toques en menos de 300 ms y a menos de
     * 48 dp = acercar un nivel alrededor del punto tocado (se queda bajo el dedo). Devuelve true si ha sido doble toque
     * (el toque simple lo decide quien llama, p. ej. elegir ruta con [routeAt]).
     */
    fun click(xPx: Float, yPx: Float): Boolean {
        if (panelLayer?.click(xPx, yPx) == true) return true
        val slopPx = DOUBLE_TAP_SLOP_DP * densityDpi / DENSITY_BASE
        val now = SystemClock.uptimeMillis()
        val double = doubleTap.onTap(xPx, yPx, now, slopPx)
        // Android Auto ya convierte el doble toque en `onScale(2)` (y entonces no manda los clics); si un host mandara
        // las dos cosas, solo cuenta la primera.
        if (double && now - lastTapZoomAtMs >= TAP_ZOOM_DEDUP_MS) {
            lastTapZoomAtMs = now
            zoomBy(1.0, xPx, yPx, DOUBLE_TAP_ZOOM_MS)
        }
        return double
    }

    /**
     * Id de la ruta bajo ([xPx], [yPx]) en un cuadrado de ±24 dp (la línea es fina, como en el móvil): primero las
     * burbujas, luego las alternativas y por último la principal. Null si no hay ninguna (vista previa: tocar la
     * alternativa la elige).
     */
    fun routeAt(xPx: Float, yPx: Float): String? {
        val map = state.map ?: return null
        val slop = ROUTE_TAP_SLOP_DP * densityDpi / DENSITY_BASE
        val box = RectF(xPx - slop, yPx - slop, xPx + slop, yPx + slop)
        for (layers in ROUTE_TAP_LAYERS) {
            val id = runCatching { map.queryRenderedFeatures(box, *layers) }.getOrNull()
                ?.firstNotNullOfOrNull { it.getStringProperty("id") }
            if (id != null) return id
        }
        return null
    }

    // ---- Diagnóstico (solo depuración: logcat NothingMap) --------------------------------------------------

    /** Empieza una medida de fotogramas (p. ej. al empezar un arrastre); [logFrameStats] la cierra. */
    fun resetFrameStats() {
        frameStats.reset()
        encodeStats.reset()
    }

    /** Escribe en logcat la mediana y el p90 de los fotogramas desde el último [resetFrameStats] o [attach]. */
    fun logFrameStats(label: String) = logFrameSummary(label)

    // ---- Interno -----------------------------------------------------------------------------------------

    private fun releaseFollow() {
        activeFit = null
        if (state.followMode != FollowMode.Ninguno) state.follow(FollowMode.Ninguno)
        onUserGesture?.invoke()
    }

    private fun applyFit(fit: Fit) {
        state.follow(FollowMode.Ninguno)
        state.fitWithin(fit.bounds, fit.marginDp, animate = false, northUp = true, content = withPanel(insetsOf(visibleArea ?: stableArea)))
    }

    private data class Fit(val bounds: BoundingBox, val marginDp: Int)

    /**
     * Carga el estilo con el acento vigente (estilo «Essential» de Ajustes: todo lo rojo a `#FCC700`, como en el móvil):
     * [AccentStyle] recolorea rutas y sprites antes de que [state] pinte la escena.
     */
    private fun loadStyle(map: MapLibreMap, view: MapView) {
        styleAccent = NColors.rojo.toArgb()
        map.setStyle(nothingStyleBuilder(view.context)) { style ->
            if (mapView !== view) return@setStyle
            AccentStyle.apply(style)
            state.onStyleLoaded(style)
            MapDebugLog.trace("estilo cargado (coche)")
        }
    }

    /**
     * El mapa del coche vive mientras dure la conexión: si el usuario cambia de estilo en el móvil con el coche
     * conectado, se recarga el estilo con el acento nuevo (volver de Essential a Nothing exige recargarlo: el
     * recoloreado no se deshace).
     */
    private fun reloadStyleIfAccentChanged() {
        val map = state.map ?: return
        val view = mapView ?: return
        if (styleAccent == NO_ACCENT || NColors.rojo.toArgb() == styleAccent) return
        MapDebugLog.trace("acento cambiado: se recarga el estilo (coche)")
        state.onStyleReloading()
        loadStyle(map, view)
    }

    private fun pushScene() {
        reloadStyleIfAccentChanged()
        state.render(
            MapScene(
                routes = routes,
                markers = markers,
                gesturesEnabled = false, // la pantalla virtual no recibe toques: los gestos llegan por el SurfaceCallback
                contentPadding = withPanel(insetsOf(stableArea)),
            ),
        )
    }

    private fun insetsOf(area: Rect?): PaddingPx {
        if (area == null || area.isEmpty || widthPx == 0 || heightPx == 0) return PaddingPx.Zero
        return PaddingPx(
            area.left.coerceIn(0, widthPx),
            area.top.coerceIn(0, heightPx),
            (widthPx - area.right).coerceIn(0, widthPx),
            (heightPx - area.bottom).coerceIn(0, heightPx),
        )
    }

    private fun stableCenter(): PointF {
        val area = insetsOf(stableArea)
        return PointF(
            (area.left + (widthPx - area.right)) / 2f,
            (area.top + (heightPx - area.bottom)) / 2f,
        )
    }

    private fun applyOverlayArea() {
        val area = stableArea?.takeIf { !it.isEmpty } ?: visibleArea?.takeIf { !it.isEmpty }
        val margin = panelMarginPx()
        panelLayer?.place(margin, visibleArea?.width(), visibleArea?.bottom ?: heightPx.takeIf { it > 0 })
        val panelRight = panelLayer?.rightEdgePx(margin)
        speedOverlay?.setArea(area?.left, area?.bottom, area?.top, area?.right, bannerLeftPx = panelRight)
        speedOverlay?.setPanel(panelRight, panelLayer?.bottomPx())
    }

    /** La tarjeta ha cambiado de tamaño: velocímetro, píldora, foco de la flecha y encuadre de la vista previa. */
    private fun onPanelLayout() {
        applyOverlayArea()
        pushScene()
        activeFit?.takeIf { state.followMode == FollowMode.Ninguno }?.let(::applyFit)
    }

    /** Margen de la tarjeta: el borde izquierdo del área visible (lo que el host deja libre en las esquinas), o 16 dp. */
    private fun panelMarginPx(): Int =
        visibleArea?.left?.takeIf { it > 0 } ?: (PANEL_MARGIN_DP * densityDpi / DENSITY_BASE).roundToInt()

    /** [insets] con el lado izquierdo ampliado hasta la tarjeta, si la hay. */
    private fun withPanel(insets: PaddingPx): PaddingPx {
        val right = panelLayer?.rightEdgePx(panelMarginPx()) ?: return insets
        return insets.copy(left = maxOf(insets.left, right))
    }

    private fun onFrameRendered(fully: Boolean, frameEncodingTime: Double, frameRenderingTime: Double) {
        if (!MapDebugLog.isEnabled(context)) return
        if (rawFramesLogged < RAW_FRAMES_TO_LOG) {
            rawFramesLogged++
            Log.i(FRAME_TAG, "coche fotograma bruto: fully=$fully encoding=$frameEncodingTime rendering=$frameRenderingTime")
        }
        // MapLibre los da en segundos (RenderFrameStatus de mbgl): se pasan a ms.
        val now = SystemClock.uptimeMillis()
        frameStats.add(frameRenderingTime * 1000.0, now)
        encodeStats.add(frameEncodingTime * 1000.0, now)
        if (frameStats.windowCount >= FRAME_LOG_WINDOW) {
            val r = frameStats.closeWindow()
            val e = encodeStats.closeWindow()
            Log.i(
                FRAME_TAG,
                "coche fotograma: n=${r.count} rendering mediana=${fmt(r.medianMs)} p90=${fmt(r.p90Ms)} ms · " +
                    "encoding mediana=${fmt(e.medianMs)} p90=${fmt(e.p90Ms)} ms · intervalo mediano=${fmt(r.medianIntervalMs)} ms " +
                    "${widthPx}x$heightPx",
            )
        }
    }

    private fun logFrameSummary(label: String) {
        if (!MapDebugLog.isEnabled(context)) return
        val r = frameStats.total() ?: return
        val e = encodeStats.total() ?: return
        Log.i(
            FRAME_TAG,
            "coche fotograma ($label): n=${r.count} rendering mediana=${fmt(r.medianMs)} p90=${fmt(r.p90Ms)} ms · " +
                "encoding mediana=${fmt(e.medianMs)} p90=${fmt(e.p90Ms)} ms",
        )
    }

    private fun fmt(value: Double): String = String.format(java.util.Locale.ROOT, "%.2f", value)

    internal companion object {
        /** Nombre del VirtualDisplay: `dumpsys display | findstr NothingMapsCar` debe dar 0 líneas tras cerrar. */
        const val DISPLAY_NAME = "NothingMapsCar"
        private const val NO_ACCENT = 0 // sin estilo cargado (ningún acento es transparente)
        private const val DENSITY_BASE = 160f

        /** Margen de los encuadres: el mismo que el de las rutas del planificador del móvil. */
        const val FIT_MARGIN_DP = 36
        private const val PANEL_MARGIN_DP = 16
        private const val BUTTON_ZOOM_MS = 300L
        private const val FLING_MIN_SPEED = 1000.0 // MapLibreConstants.VELOCITY_THRESHOLD_IGNORE_FLING
        private const val FLING_BASE_MS = 150.0 // MapLibreConstants.ANIMATION_DURATION_FLING_BASE
        private const val FRAME_LOG_WINDOW = 60
        private const val FRAME_TAG = "NothingMap"
        private const val RAW_FRAMES_TO_LOG = 12
        private const val DOUBLE_TAP_SLOP_DP = 48f
        private const val DOUBLE_TAP_ZOOM_MS = 300L
        private const val TAP_ZOOM_TOLERANCE = 0.05 // un solo evento de ×2 (o ×0,5) ± 5 % = salto de doble toque
        private const val TAP_ZOOM_DEDUP_MS = 400L
        private const val INERTIA_RELEASE_MS = 90L // sin arrastres en este tiempo = dedo levantado
        private const val INERTIA_WINDOW_MS = 100L // velocidad con los arrastres de los últimos 100 ms
        private const val ROUTE_TAP_SLOP_DP = 24f
        private val ROUTE_TAP_LAYERS = listOf(
            arrayOf("route-bubbles"),
            ALT_ROUTE_LAYERS,
            arrayOf(
                "route-coche-main-halo", "route-coche-main", "route-coche-traveled",
                "route-pie-main-halo", "route-pie-main", "route-pie-main-dots", "route-pie-traveled",
                "route-bici-main-halo", "route-bici-main", "route-bici-traveled",
            ),
        )
        /** Tope del hilo de pintado (0 = sin tope): sin él, TextureView pinta a cientos de fps mientras carga y resta GPU al móvil. */
        private const val MAX_FPS = 60
        private val SCROLL_ONE = floatArrayOf(1f, 1f)

        /** Tope del mapa de MapLibre mientras una skin del motor propio lo tapa. */
        private const val SKIN_MAP_FPS = 2
    }
}

/** Tiempos de pintado de fotograma del mapa del coche: mediana y p90 por ventana y de toda la sesión (criterio 6). */
internal class FrameStats {
    data class Summary(val count: Int, val medianMs: Double, val p90Ms: Double, val medianIntervalMs: Double)

    private val window = ArrayList<Double>(64)
    private val intervals = ArrayList<Double>(64)
    private val all = ArrayList<Double>(1024)
    private var lastAtMs = -1L

    val windowCount: Int get() = window.size

    fun reset() {
        window.clear()
        intervals.clear()
        all.clear()
        lastAtMs = -1L
    }

    fun add(renderMs: Double, atMs: Long) {
        window += renderMs
        if (all.size < MAX_ALL) all += renderMs
        if (lastAtMs >= 0) intervals += (atMs - lastAtMs).toDouble()
        lastAtMs = atMs
    }

    fun closeWindow(): Summary {
        val summary = Summary(window.size, percentile(window, 0.5), percentile(window, 0.9), percentile(intervals, 0.5))
        window.clear()
        intervals.clear()
        return summary
    }

    fun total(): Summary? =
        if (all.isEmpty()) null else Summary(all.size, percentile(all, 0.5), percentile(all, 0.9), 0.0)

    private companion object {
        const val MAX_ALL = 100_000

        fun percentile(values: List<Double>, q: Double): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val index = ((sorted.size - 1) * q).roundToInt().coerceIn(0, sorted.size - 1)
            return sorted[index]
        }
    }
}

/** Doble toque a partir de toques sueltos (`onClick` del coche): dos en menos de [timeoutMs] y a menos de `slopPx`. */
internal class DoubleTapDetector(private val timeoutMs: Long) {
    private var lastAtMs = NONE
    private var lastX = 0f
    private var lastY = 0f

    /** true si este toque cierra un doble toque (y entonces no cuenta como primero del siguiente). */
    fun onTap(x: Float, y: Float, atMs: Long, slopPx: Float): Boolean {
        val double = lastAtMs != NONE && atMs - lastAtMs in 0..timeoutMs && hypot(x - lastX, y - lastY) <= slopPx
        if (double) {
            lastAtMs = NONE
        } else {
            lastAtMs = atMs
            lastX = x
            lastY = y
        }
        return double
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
    }
}

/**
 * Velocidad de arrastre a partir de los `onScroll` del coche (px por evento, con su hora): desplazamiento de los
 * eventos de la última ventana de [windowMs] dividido por el tiempo que abarcan. Null si no hay dos eventos.
 */
internal class ScrollInertia(private val windowMs: Long) {
    private val times = ArrayDeque<Long>()
    private val dxs = ArrayDeque<Float>()
    private val dys = ArrayDeque<Float>()

    fun add(dxPx: Float, dyPx: Float, atMs: Long) {
        times.addLast(atMs)
        dxs.addLast(dxPx)
        dys.addLast(dyPx)
        while (times.isNotEmpty() && atMs - times.first() > windowMs) {
            times.removeFirst()
            dxs.removeFirst()
            dys.removeFirst()
        }
    }

    fun velocityPxPerS(): Pair<Float, Float>? {
        if (times.size < 2) return null
        val spanMs = (times.last() - times.first()).coerceAtLeast(1L)
        // El primer evento marca el inicio de la ventana: su desplazamiento ocurrió antes.
        val dx = dxs.drop(1).sum()
        val dy = dys.drop(1).sum()
        return dx * 1000f / spanMs to dy * 1000f / spanMs
    }

    val hasSamples: Boolean get() = times.isNotEmpty()

    fun clear() {
        times.clear()
        dxs.clear()
        dys.clear()
    }
}
