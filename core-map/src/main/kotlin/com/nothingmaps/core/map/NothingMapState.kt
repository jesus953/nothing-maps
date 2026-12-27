package com.nothingmaps.core.map

import android.view.Choreographer
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nothingmaps.core.map.overlay.MarkerFeatures
import com.nothingmaps.core.map.overlay.RadarPinBitmap
import com.nothingmaps.core.map.overlay.RouteBubbleBitmaps
import com.nothingmaps.core.map.overlay.RouteFeatures
import com.nothingmaps.core.model.BoundingBox
import com.nothingmaps.core.model.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun rememberNothingMapState(): NothingMapState = remember { NothingMapState() }

/**
 * Puente entre quien pinta el mapa (`NothingMap` en el móvil; el host de superficie del coche) y el `MapLibreMap`:
 * ciclo de vida ([attach]/[onStyleLoaded]/[detach]), cámara (plan §2.8: [moveTo], [fit], [follow]) y escena
 * ([render]: rutas, burbujas, marcadores, POI oculto, padding). La escena se aplica por diferencias: solo se toca
 * el estilo en lo que cambia, y se reaplica entera tras cada carga de estilo. El puck/la flecha y la cámara que
 * lo sigue se mueven en un bucle por fotograma (Choreographer) con [FollowAnimator], que se para cuando no hay nada
 * que mover. Todo en el hilo principal.
 */
class NothingMapState internal constructor() {

    internal var map: MapLibreMap? = null
        private set
    internal var mapView: MapView? = null
        private set
    private var style: Style? = null
    private var bubblePixelRatio: Float = 1f

    private val motion = FollowAnimator()

    /** Modo de seguimiento actual; un gesto del usuario sobre el mapa lo pasa a [FollowMode.Ninguno]. */
    val followMode: FollowMode get() = motion.mode

    private val _camera = MutableStateFlow(CameraSnapshot(LatLng(0.0, 0.0), 0.0, 0f, 0.0))
    val camera: StateFlow<CameraSnapshot> = _camera.asStateFlow()

    // Callbacks de la composición actual: los actualiza `NothingMap` en cada recomposición; los leen los listeners
    // nativos (registrados una sola vez) para no reinstalarlos en cada frame.
    internal var onPoiClick: ((MapPoi) -> Unit)? = null
    internal var onLongPress: ((LatLng) -> Unit)? = null
    internal var onRouteClick: ((String) -> Unit)? = null
    internal var onDestinationDragged: ((LatLng) -> Unit)? = null
    internal var onUserGesture: (() -> Unit)? = null
    internal var onUserMarkerClick: ((String) -> Unit)? = null
    internal var onSavedPlaceClick: ((String) -> Unit)? = null

    // ---- Escena deseada y lo último aplicado --------------------------------------------------------
    private var desired = MapScene()
    private var appliedToMap: MapScene? = null
    private var appliedToStyle: MapScene? = null
    private val appliedBubbles = mutableMapOf<String, BubbleKey>()
    private val basePoiFilters = mutableMapOf<String, Expression?>()
    private var draggedDestination: LatLng? = null
    private var fixedFeatures: List<Feature> = emptyList()
    private var markersDirty = true
    private var drawnLead: MapMarkers? = null

    internal val destinationDraggable: Boolean get() = desired.markers.destinationDraggable
    internal val destinationPosition: LatLng? get() = draggedDestination ?: desired.markers.destination

    // ---- Cámara ---------------------------------------------------------------------------------------
    private var lastFrame: CameraFrame? = null
    private var lastPadding = PaddingPx.Zero
    private var cameraPlaced = false // la cámara ya se ha colocado (seguir, moveTo, fit o gesto)
    private var pendingCamera: (() -> Unit)? = null // moveTo/fit pedidos antes de tener mapa con tamaño

    // ---- Bucle por fotograma ------------------------------------------------------------------------
    private var framePosted = false
    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        framePosted = false
        onFrame(frameTimeNanos / 1_000_000L)
    }
    private val idleListener = MapLibreMap.OnCameraIdleListener { publishCameraSnapshot() }
    private val moveStartedListener = MapLibreMap.OnCameraMoveStartedListener { reason ->
        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
            // Al tocar el mapa se deja de seguir la ubicación (si no, al soltar vuelve al puck).
            cameraPlaced = true
            follow(FollowMode.Ninguno)
            onUserGesture?.invoke()
        }
    }
    private val layoutListener = View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
        // El foco al 70 % se calcula con la altura real: se recoloca la cámara al cambiar el tamaño.
        if (r - l != oldR - oldL || b - t != oldB - oldT) {
            lastFrame = null
            requestFrame()
        }
    }

    // ---- Ciclo de vida ----------------------------------------------------------------------------------

    internal fun attach(map: MapLibreMap, mapView: MapView) {
        this.map = map
        this.mapView = mapView
        bubblePixelRatio = mapView.pixelRatio.takeIf { it > 0f } ?: 1f
        map.addOnCameraIdleListener(idleListener)
        map.addOnCameraMoveStartedListener(moveStartedListener)
        mapView.addOnLayoutChangeListener(layoutListener)
        appliedToMap = null
        lastFrame = null
        sync()
        requestFrame()
    }

    internal fun onStyleLoaded(style: Style) {
        this.style = style
        // Estilo nuevo: capas y fuentes nuevas, así que se reaplica toda la escena.
        appliedToStyle = null
        addRadarLayer(style)
        appliedBubbles.clear()
        basePoiFilters.clear()
        markersDirty = true
        drawnLead = null
        sync()
        requestFrame()
        publishCameraSnapshot()
    }

    /**
     * Se va a cargar otro estilo en el mismo mapa (el coche al cambiar el acento): el actual deja de valer (MapLibre
     * lanza si se toca un estilo sustituido), así que hasta el próximo [onStyleLoaded] no se toca ninguno.
     */
    internal fun onStyleReloading() {
        style = null
        appliedToStyle = null
        appliedBubbles.clear()
        basePoiFilters.clear()
        markersDirty = true
        drawnLead = null
    }

    /** Suelta el mapa (al salir de la composición o al perder la superficie del coche). El estado se conserva. */
    internal fun detach() {
        if (framePosted) {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            framePosted = false
        }
        map?.removeOnCameraIdleListener(idleListener)
        map?.removeOnCameraMoveStartedListener(moveStartedListener)
        mapView?.removeOnLayoutChangeListener(layoutListener)
        map = null
        mapView = null
        style = null
        appliedToMap = null
        appliedToStyle = null
        appliedBubbles.clear()
        basePoiFilters.clear()
        markersDirty = true
        drawnLead = null
        lastFrame = null
        cameraPlaced = false // el próximo mapa (p. ej. la superficie del coche al volver) arranca con su cámara por defecto
    }

    // ---- Cámara (contrato §2.8) ----------------------------------------------------------------------

    fun moveTo(target: LatLng, zoom: Double, bearing: Float = 0f, pitch: Double = 0.0, animate: Boolean = true) {
        val map = map
        val view = mapView
        if (map == null || view == null || view.width == 0 || view.height == 0) {
            pendingCamera = { moveTo(target, zoom, bearing, pitch, animate = false) }
            requestFrame()
            return
        }
        pendingCamera = null
        val padding = CameraFocus.padding(desired.contentPadding, view.height, CameraFocus.focalYOf(motion.mode))
        val position = CameraPosition.Builder()
            .target(target.toMapLibre())
            .zoom(zoom)
            .bearing(bearing.toDouble())
            .tilt(pitch)
            .padding(padding.toDoubleArray())
            .build()
        val update = CameraUpdateFactory.newCameraPosition(position)
        lastFrame = null
        lastPadding = padding
        cameraPlaced = true
        if (animate) map.easeCamera(update, EASE_DURATION_MS) else map.moveCamera(update)
    }

    /**
     * Encaja [bounds] con [paddingDp] de margen sobre el área útil; el zoom se redondea hacia abajo (orden de T2.3).
     * [animate]: transición suave en vez de salto (resumen de fin de ruta: zoom out a toda la traza). [northUp]: norte
     * arriba y sin inclinación (si no, se encaja con el rumbo y la inclinación actuales, como hasta ahora).
     */
    fun fit(bounds: BoundingBox, paddingDp: Int = 36, animate: Boolean = false, northUp: Boolean = false) =
        fitWithin(bounds, paddingDp, animate, northUp, content = null)

    /**
     * [fit] sobre otra zona libre que la de la escena ([content]; null = `contentPadding`): el coche encuadra en el
     * área VISIBLE del host mientras el foco de seguimiento va sobre la ESTABLE (D-29). Si aún no hay mapa con tamaño,
     * queda pendiente y se aplica en el primer fotograma, antes que el seguimiento (que entonces arranca desde aquí).
     */
    internal fun fitWithin(bounds: BoundingBox, paddingDp: Int, animate: Boolean, northUp: Boolean, content: PaddingPx?) {
        val map = map
        val view = mapView
        if (map == null || view == null || view.width == 0 || view.height == 0) {
            pendingCamera = { fitWithin(bounds, paddingDp, animate = false, northUp = northUp, content = content) }
            requestFrame()
            return
        }
        pendingCamera = null
        val extra = (paddingDp * view.resources.displayMetrics.density).roundToInt()
        val area = content ?: desired.contentPadding
        val padding = PaddingPx(area.left + extra, area.top + extra, area.right + extra, area.bottom + extra)
        val mlBounds = LatLngBounds.from(bounds.north, bounds.east, bounds.south, bounds.west)
        val paddingArray = intArrayOf(padding.left, padding.top, padding.right, padding.bottom)
        val fitted = runCatching {
            if (northUp) {
                map.getCameraForLatLngBounds(mlBounds, paddingArray, 0.0, 0.0)
            } else {
                map.getCameraForLatLngBounds(mlBounds, paddingArray)
            }
        }.getOrNull() ?: return
        // El padding va explícito: si no, MapLibre conservaría el del último movimiento (p. ej. el foco al 70 %).
        val flattened = CameraPosition.Builder(fitted).zoom(floor(fitted.zoom)).padding(padding.toDoubleArray()).build()
        lastFrame = null
        lastPadding = padding
        cameraPlaced = true
        val update = CameraUpdateFactory.newCameraPosition(flattened)
        if (animate) map.easeCamera(update, FIT_ANIMATION_MS) else map.moveCamera(update)
    }

    /**
     * Ninguno | NorteArriba(zoom) | RumboArriba(zoom, pitch, focalY): plan §2.8. Pedir el mismo modo no hace nada.
     * [intro]: si ya hay puck/flecha, se pasa a seguir con el fundido largo de la entrada en la navegación (desde la
     * ruta entera hasta la flecha) en vez del de recentrar.
     */
    fun follow(mode: FollowMode, intro: Boolean = false) {
        if (!motion.setMode(mode, currentCamera(), nowMs(), intro)) return
        lastFrame = null
        requestFrame()
    }

    /**
     * Coloca la cámara tal cual (la que se veía en la superficie anterior del coche al volver a tenerla) y cuenta como
     * colocada: recentrar luego se funde desde ella en vez de entrar desde lejos.
     */
    internal fun placeCamera(position: CameraPosition) {
        val map = map ?: return
        map.moveCamera(CameraUpdateFactory.newCameraPosition(position))
        lastFrame = null
        position.padding?.takeIf { it.size == 4 }?.let { p ->
            lastPadding = PaddingPx(p[0].roundToInt(), p[1].roundToInt(), p[2].roundToInt(), p[3].roundToInt())
        }
        cameraPlaced = true
    }

    /** La cámara que se ve ahora, o null si aún no se ha colocado (entonces seguir empieza con la entrada animada). */
    private fun currentCamera(): CameraFrame? {
        if (!cameraPlaced) return null
        val view = mapView ?: return null
        if (view.width == 0 || view.height == 0) return null
        val position = map?.cameraPosition ?: return null
        val target = position.target ?: return null
        return CameraFrame(LatLng(target.latitude, target.longitude), position.zoom, position.bearing.toFloat(), position.tilt, lastPadding)
    }

    private fun publishCameraSnapshot() {
        val position = map?.cameraPosition ?: return
        val target = position.target ?: return
        _camera.value = CameraSnapshot(LatLng(target.latitude, target.longitude), position.zoom, position.bearing.toFloat(), position.tilt)
    }

    // ---- Escena ---------------------------------------------------------------------------------------

    /**
     * Lo que se quiere ver. Barato si nada cambia (se llama en cada recomposición): compara con lo último aplicado
     * y solo toca el estilo en lo que difiere. El puck/la flecha no se pintan aquí sino en el bucle por fotograma.
     */
    internal fun render(scene: MapScene) {
        val previous = desired
        if (scene.markers.destination != previous.markers.destination) draggedDestination = null
        desired = scene
        val m = scene.markers
        val pm = previous.markers
        if (m.puck != pm.puck || m.navArrow != pm.navArrow) {
            val puck = m.puck
            val arrow = m.navArrow
            when {
                puck != null -> motion.onLead(puck.position, puck.headingDeg, puck.speedMps, puck.courseDeg, nowMs(), currentCamera())
                arrow != null -> motion.onLead(arrow.position, arrow.bearingDeg, arrow.speedMps, arrow.bearingDeg, nowMs(), currentCamera())
            }
            requestFrame()
        }
        sync()
    }

    /** Arrastre del pin de destino (`destinationDraggable`): repinta solo el destino, sin tocar el resto. */
    internal fun updateDraggedDestination(position: LatLng) {
        draggedDestination = position
        markersDirty = true
        requestFrame()
    }

    private fun sync() {
        val map = map ?: return
        val scene = desired
        val mapChanges = SceneChanges.between(appliedToMap, scene)
        if (mapChanges.gestures) map.uiSettings.setAllGesturesEnabled(scene.gesturesEnabled)
        if (mapChanges.padding && motion.mode != FollowMode.Ninguno) {
            lastFrame = null
            requestFrame() // el seguimiento recoloca la cámara con el padding nuevo
        }
        appliedToMap = scene

        val style = style ?: return
        val changes = SceneChanges.between(appliedToStyle, scene)
        if (changes.bubbles) applyBubbles(style, scene.routes)
        if (changes.routes) style.getSourceAs<GeoJsonSource>(ROUTES_SOURCE)?.setGeoJson(RouteFeatures.build(scene.routes))
        if (changes.fixedMarkers) {
            markersDirty = true
            requestFrame()
        }
        if (changes.results) style.getSourceAs<GeoJsonSource>(RESULTS_SOURCE)?.setGeoJson(MarkerFeatures.results(scene.markers))
        if (changes.userMarkers) {
            style.getSourceAs<GeoJsonSource>(USER_MARKERS_SOURCE)?.setGeoJson(MarkerFeatures.userMarkers(scene.markers))
        }
        if (changes.saved) style.getSourceAs<GeoJsonSource>(SAVED_SOURCE)?.setGeoJson(MarkerFeatures.saved(scene.markers))
        if (changes.radars) style.getSourceAs<GeoJsonSource>(RADARS_SOURCE)?.setGeoJson(MarkerFeatures.radars(scene.markers))
        if (changes.hidePoi || changes.businesses) applyPoiFilters(style, scene.hidePoiAt, scene.showBusinesses)
        if (changes.houseNumbers) {
            style.getLayer(HOUSE_NUMBERS_LAYER)?.setProperties(
                PropertyFactory.visibility(if (scene.showHouseNumbers) Property.VISIBLE else Property.NONE),
            )
        }
        appliedToStyle = scene
    }

    /** Capa de radares (F10): no está en `nothing-dark.json`, se añade al cargar el estilo, bajo el puck, desde z11. */
    private fun addRadarLayer(style: Style) {
        if (style.getSource(RADARS_SOURCE) != null) return
        val context = mapView?.context ?: return
        // Mismo criterio que las burbujas: el bitmap se dibuja a `pixelRatio` px por dp.
        style.addImage(RadarPinBitmap.IMAGE_ID, RadarPinBitmap.render(context, bubblePixelRatio))
        style.addSource(GeoJsonSource(RADARS_SOURCE))
        val layer = SymbolLayer(RADARS_SOURCE, RADARS_SOURCE)
            .withProperties(
                PropertyFactory.iconImage(RadarPinBitmap.IMAGE_ID),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
        layer.minZoom = 11f
        if (style.getLayer(RADARS_BELOW) != null) style.addLayerBelow(layer, RADARS_BELOW) else style.addLayer(layer)
    }

    private fun applyBubbles(style: Style, routes: List<RouteDisplay>) {
        val context = mapView?.context ?: return
        val update = bubbleUpdate(appliedBubbles, routes)
        for (imageId in update.remove) {
            style.removeImage(imageId)
            appliedBubbles.remove(imageId)
        }
        val keys = bubbleKeys(update.draw)
        for (route in update.draw) {
            val text = route.bubble ?: continue
            val imageId = RouteFeatures.bubbleImageId(route.id)
            style.addImage(imageId, RouteBubbleBitmaps.render(context, route, text, bubblePixelRatio))
            keys[imageId]?.let { appliedBubbles[imageId] = it }
        }
    }

    /**
     * Filtros en caliente de `pois`/`pois-destacados` (sin recargar el estilo): sobre el filtro original de la capa
     * se suman (a) el minimapa de la ficha (D-09/§2.8), que oculta el POI que coincide con el lugar, y (b) el ajuste
     * «Mostrar negocios en el mapa», que con [showBusinesses] = `false` deja solo emblemáticos y servicios públicos
     * ([PoiVisibility]). Los guardados del usuario van en otra fuente y no se tocan.
     */
    private fun applyPoiFilters(style: Style, hidePoiAt: LatLng?, showBusinesses: Boolean) {
        for (layerId in POI_LAYER_IDS) {
            val layer = style.getLayerAs<SymbolLayer>(layerId) ?: continue
            val base = basePoiFilters.getOrPut(layerId) { layer.filter }
            val extra = buildList {
                if (!showBusinesses) add(PoiVisibility.hideBusinessesFilter())
                if (hidePoiAt != null) add(Expression.not(Expression.within(squareAround(hidePoiAt))))
            }
            layer.setFilter(
                when {
                    extra.isEmpty() -> base ?: Expression.literal(true)
                    base != null -> Expression.all(base, *extra.toTypedArray())
                    else -> Expression.all(*extra.toTypedArray())
                },
            )
        }
    }

    private fun squareAround(center: LatLng): Polygon {
        val ring = listOf(
            Point.fromLngLat(center.lon - HIDE_POI_DEG, center.lat - HIDE_POI_DEG),
            Point.fromLngLat(center.lon + HIDE_POI_DEG, center.lat - HIDE_POI_DEG),
            Point.fromLngLat(center.lon + HIDE_POI_DEG, center.lat + HIDE_POI_DEG),
            Point.fromLngLat(center.lon - HIDE_POI_DEG, center.lat + HIDE_POI_DEG),
            Point.fromLngLat(center.lon - HIDE_POI_DEG, center.lat - HIDE_POI_DEG),
        )
        return Polygon.fromLngLats(listOf(ring))
    }

    // ---- Bucle por fotograma --------------------------------------------------------------------------

    private fun requestFrame() {
        if (framePosted || map == null) return
        framePosted = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun onFrame(now: Long) {
        val view = mapView ?: return
        if (map == null) return
        pendingCamera?.let { op -> if (view.width > 0 && view.height > 0) op() }
        // Entrada pendiente sin cámara de partida: si un encuadre pendiente (la ruta entera) se acaba de aplicar, se
        // entra desde él en vez de desde lejos (en el coche la escena llega antes que la superficie).
        val placed = if (motion.needsIntroOrigin) currentCamera() else null
        val frame = motion.frame(now, desired.contentPadding, view.height, placed)
        drawMarkers(frame.lead)
        frame.camera?.let(::applyCamera)
        if (frame.animating) requestFrame()
    }

    /** Fuente `markers`: el puck/la flecha con la posición y el rumbo suavizados + destino y marcado (guardados). */
    private fun drawMarkers(sample: LeadSample?) {
        val style = style ?: return
        val m = desired.markers
        val lead = MapMarkers(
            puck = m.puck?.let { puck ->
                sample?.let { puck.copy(position = it.position, headingDeg = it.bearing) } ?: puck
            },
            navArrow = m.navArrow?.let { arrow ->
                sample?.let { arrow.copy(position = it.position, bearingDeg = it.bearing ?: arrow.bearingDeg) } ?: arrow
            },
        )
        if (!markersDirty && lead == drawnLead) return
        // Cada escritura de esta fuente crea símbolos nuevos y MapLibre recoloca TODAS las etiquetas del mapa cada
        // 30 ms en vez de cada 300; con mucho zoom en ciudad (miles de POIs y portales en la tesela) eso son tirones
        // continuos solo por el temblor de la brújula con el móvil en la mano (cliente, 27-dic). Lo que no se nota en
        // pantalla no se reescribe.
        if (!markersDirty && !leadVisiblyChanged(drawnLead, lead, metersPerPixel(lead))) return
        val source = style.getSourceAs<GeoJsonSource>(MARKERS_SOURCE) ?: return
        if (markersDirty) {
            fixedFeatures = MarkerFeatures.fixed(m.copy(destination = destinationPosition), desired.staticDestination)
        }
        // Síncrono: el marcador se mueve en el mismo fotograma que la cámara (asíncrono iría un frame por detrás).
        source.setGeoJsonSync(FeatureCollection.fromFeatures(MarkerFeatures.lead(lead) + fixedFeatures))
        drawnLead = lead
        markersDirty = false
    }

    /** Metros por píxel del mapa en la latitud del marcador (0 si aún no hay mapa: entonces siempre se redibuja). */
    private fun metersPerPixel(lead: MapMarkers): Double {
        val lat = lead.puck?.position?.lat ?: lead.navArrow?.position?.lat ?: return 0.0
        return runCatching { map?.projection?.getMetersPerPixelAtLatitude(lat) }.getOrNull() ?: 0.0
    }

    private fun applyCamera(frame: CameraFrame) {
        if (frame == lastFrame) return
        val map = map ?: return
        val position = CameraPosition.Builder()
            .target(frame.target.toMapLibre())
            .zoom(frame.zoom)
            .bearing(frame.bearing.toDouble())
            .tilt(frame.pitch)
            .padding(frame.padding.toDoubleArray()) // foco (70 % en rumbo arriba) explícito en cada fotograma
            .build()
        map.moveCamera(CameraUpdateFactory.newCameraPosition(position))
        lastFrame = frame
        lastPadding = frame.padding
        cameraPlaced = true
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L // misma base que el frameTimeNanos del Choreographer

    internal companion object {
        const val ROUTES_SOURCE = "routes"
        const val MARKERS_SOURCE = "markers"
        const val RESULTS_SOURCE = "results"
        const val USER_MARKERS_SOURCE = "user-markers"
        const val SAVED_SOURCE = "saved"
        const val RADARS_SOURCE = "radars"
        private const val RADARS_BELOW = "puck-accuracy"
        val POI_LAYER_IDS = listOf("pois", "pois-parking-sin-nombre", "pois-destacados", "pois-estaciones", "pois-accesos")
        const val HOUSE_NUMBERS_LAYER = "portales"
        private const val EASE_DURATION_MS = 750
        private const val FIT_ANIMATION_MS = 1_200
        private const val HIDE_POI_DEG = 0.0003 // ~30 m: basta para no solapar el pin del propio lugar
    }
}

internal fun LatLng.toMapLibre(): org.maplibre.android.geometry.LatLng = org.maplibre.android.geometry.LatLng(lat, lon)
