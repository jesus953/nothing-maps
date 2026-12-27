package com.nothingmaps.core.map

import com.nothingmaps.core.i18n.tr
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.nothingmaps.core.model.LatLng
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point
import kotlin.math.hypot

internal const val STYLE_URI = "asset://style/nothing-dark.json"

// Sprite: Native pide el @2x a 2,625 dpi y amplia los iconos (orden de esta tarea); se fuerza el
// pixelRatio a 3 para que cargue el @3x, mas nitido a esa densidad.
private const val SPRITE_PIXEL_RATIO = 3f

internal val ALT_ROUTE_LAYERS = arrayOf(
    "route-coche-alt-halo", "route-coche-alt",
    "route-pie-alt-halo", "route-pie-alt",
    "route-bici-alt-halo", "route-bici-alt",
)
private val POI_CLICK_LAYERS = arrayOf("pois", "pois-parking-sin-nombre", "pois-destacados", "pois-estaciones", "pois-accesos", "pois-guardados") // guardado sin onSavedPlaceClick: como un POI
private val USER_MARKER_LAYERS = arrayOf("user-markers-disc", "user-markers")
private val SAVED_LAYERS = arrayOf("pois-guardados-disco", "pois-guardados")
private const val MARKER_TOUCH_DP = 16f
private const val DRAG_TOUCH_SLOP_DP = 24f

/**
 * El mapa de Nothing Maps (plan §2.8): `MapView` de MapLibre envuelto en Compose sobre el estilo
 * `asset://style/nothing-dark.json`. Superpone rutas (`overlay/RouteFeatures`) y marcadores
 * (`overlay/MarkerFeatures`) como fuentes GeoJSON y expone clic en POI, long-press, arrastre del
 * destino y la camara de [NothingMapState].
 */
@Composable
fun NothingMap(
    state: NothingMapState,
    modifier: Modifier = Modifier,
    routes: List<RouteDisplay> = emptyList(),
    markers: MapMarkers = MapMarkers(),
    interactive: Boolean = true,
    showHouseNumbers: Boolean = true,
    labelScale: Float = 1f,
    hidePoiAt: LatLng? = null,
    showBusinesses: Boolean = LocalShowBusinesses.current,
    contentPadding: PaddingValues = PaddingValues(),
    onPoiClick: ((MapPoi) -> Unit)? = null,
    onLongPress: ((LatLng) -> Unit)? = null,
    onRouteClick: ((String) -> Unit)? = null,
    onDestinationDragged: ((LatLng) -> Unit)? = null,
    onUserGesture: (() -> Unit)? = null,
    onUserMarkerClick: ((String) -> Unit)? = null,
    onSavedPlaceClick: ((String) -> Unit)? = null,
) {
    // labelScale: reservado para el reescalado de texto de los minimapas; los tamanos de §6 ya
    // interpolan por zoom, y remultiplicar cada expresion de text-size queda fuera de esta entrega.
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val context = androidx.compose.ui.platform.LocalContext.current
    // Un solo MapView por composición (patrón de maps-compose): se crea una vez y se destruye al salir.
    val mapView = remember {
        val ctx = context
        MapHttp.install(ctx)
        MapDebugLog.install(ctx)
        val options = MapLibreMapOptions.createFromAttributes(ctx)
            .pixelRatio(SPRITE_PIXEL_RATIO)
            .textureMode(true) // TextureView: se compone bien dentro de Compose (SurfaceView deja huecos)
            .foregroundLoadColor(com.nothingmaps.core.ui.theme.NColors.g14.toArgb())
        MapView(ctx, options).apply {
            // Sin adb, un fallo de carga del estilo solo se ve así: se avisa en pantalla con el motivo.
            addOnDidFinishLoadingStyleListener { MapDebugLog.trace("estilo cargado") }
            addOnDidFinishRenderingFrameListener(object : MapView.OnDidFinishRenderingFrameListener {
                var first = true
                val perfMeter = MapDebugLog.isEnabled(ctx)
                override fun onDidFinishRenderingFrame(fully: Boolean, frameEncodingTime: Double, frameRenderingTime: Double) {
                    if (first) { first = false; MapDebugLog.trace("primer frame") }
                    // Los tiempos de MapLibre vienen en segundos.
                    if (perfMeter) MapPerfMeter.onFrame(System.nanoTime(), (frameEncodingTime + frameRenderingTime) * 1000.0)
                }
            })
            addOnDidFailLoadingMapListener { message ->
                MapDebugLog.add("FALLO: $message")
                android.widget.Toast.makeText(ctx, "${tr("Mapa", "Map", "Mapa")}: $message", android.widget.Toast.LENGTH_LONG).show()
            }
            onCreate(null)
            getMapAsync { map ->
                MapDebugLog.trace("mapa listo")
                state.attach(map, this)
                map.uiSettings.setLogoEnabled(false)
                map.uiSettings.setAttributionEnabled(false)
                wireListeners(map, state, this)
                map.setStyle(nothingStyleBuilder(ctx)) { style ->
                    AccentStyle.apply(style) // estilo Essential: el rojo del mapa pasa al acento
                    state.onStyleLoaded(style)
                }
            }
            }
    }
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { MapDebugLog.trace("onStart"); mapView.onStart() }
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(mapView) {
        MapDebugLog.trace("crear MapView")
        onDispose {
            MapDebugLog.trace("destruir MapView")
            state.detach()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Skin del motor propio (p. ej. Neon Coast) encima del mapa: misma idea que en el coche — el MapView sigue
    // recibiendo los gestos y llevando la cámara, y la capa la copia en cada fotograma.
    val skinId by MapSkins.skinId.collectAsState()
    val skinLayer = remember(skinId) { MapSkins.factory?.invoke(context.applicationContext, skinId) }
    val mapRoot = remember {
        android.widget.FrameLayout(context).apply {
            addView(mapView, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }
    val areaOffsetY = androidx.compose.runtime.rememberUpdatedState(
        with(density) { (contentPadding.calculateTopPadding().toPx() - contentPadding.calculateBottomPadding().toPx()) / 2f },
    )
    DisposableEffect(skinLayer) {
        val layer = skinLayer
        if (layer == null) {
            onDispose {}
        } else {
            val view = layer.createView(context, SPRITE_PIXEL_RATIO)
            mapRoot.addView(view, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
            var slow = false
            val pump = object : android.view.Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    val c = state.map?.cameraPosition
                    val target = c?.target
                    if (c != null && target != null) {
                        val p = c.padding
                        val ox = if (p != null && p.size == 4) ((p[0] - p[2]) / 2.0).toFloat() else 0f
                        val oy = if (p != null && p.size == 4) ((p[1] - p[3]) / 2.0).toFloat() else 0f
                        val following = state.followMode != FollowMode.Ninguno
                        // El mapa tapado solo pinta a 60 fps cuando lo mueve el usuario (sus inercias avanzan al pintar).
                        // Si el motor de la skin ha muerto, el mapa de debajo es el que se ve: no se frena.
                        val cover = following && !layer.isDead
                        if (cover != slow) {
                            slow = cover
                            mapView.setMaximumFps(if (cover) 2 else 120)
                        }
                        layer.onCamera(
                            com.nothingmaps.core.map.surface.SkinCamera(
                                target.latitude, target.longitude, c.zoom, c.bearing,
                                flat = !following && c.zoom < 13.5, following = following,
                                offsetXPx = ox, offsetYPx = oy, areaOffsetYPx = areaOffsetY.value, mirror = true,
                            ),
                        )
                    }
                    android.view.Choreographer.getInstance().postFrameCallback(this)
                }
            }
            android.view.Choreographer.getInstance().postFrameCallback(pump)
            onDispose {
                android.view.Choreographer.getInstance().removeFrameCallback(pump)
                mapRoot.removeView(view)
                mapView.setMaximumFps(120)
                layer.destroy()
            }
        }
    }

    val debugEnabled = remember { MapDebugLog.isEnabled(context) }
    val debugLines by MapDebugLog.lines.collectAsState()
    androidx.compose.foundation.layout.Box(modifier = modifier) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { mapRoot },
        update = { _ ->
            // Se ejecuta en cada recomposición (la brújula recompone decenas de veces por segundo): solo se pasa la
            // escena; NothingMapState aplica lo que cambie y mueve el puck/la flecha en su bucle por fotograma.
            state.onPoiClick = onPoiClick
            state.onLongPress = onLongPress
            state.onRouteClick = onRouteClick
            state.onDestinationDragged = onDestinationDragged
            state.onUserGesture = onUserGesture
            state.onUserMarkerClick = onUserMarkerClick
            state.onSavedPlaceClick = onSavedPlaceClick
            skinLayer?.onScene(routes, markers)
            state.render(
                MapScene(
                    routes = routes,
                    markers = markers,
                    staticDestination = !interactive,
                    gesturesEnabled = interactive,
                    showHouseNumbers = showHouseNumbers,
                    hidePoiAt = hidePoiAt,
                    showBusinesses = showBusinesses,
                    contentPadding = with(density) {
                        PaddingPx(
                            contentPadding.calculateLeftPadding(layoutDirection).roundToPx(),
                            contentPadding.calculateTopPadding().roundToPx(),
                            contentPadding.calculateRightPadding(layoutDirection).roundToPx(),
                            contentPadding.calculateBottomPadding().roundToPx(),
                        )
                    },
                ),
            )
        },
    )
    if (debugEnabled) {
        // Medidor de fluidez (solo versiones de prueba): discreto, arriba a la izquierda bajo el buscador.
        val perf by MapPerfMeter.text.collectAsState()
        perf?.let {
            androidx.compose.foundation.text.BasicText(
                text = it,
                style = androidx.compose.ui.text.TextStyle(color = com.nothingmaps.core.ui.theme.NColors.g57, fontSize = 10.sp),
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.TopStart)
                    .padding(start = 10.dp, top = contentPadding.calculateTopPadding() + 4.dp),
            )
        }
    }
    if (debugEnabled && debugLines.isNotEmpty()) {
        androidx.compose.foundation.text.BasicText(
            text = debugLines.joinToString(separator = "\n"),
            style = androidx.compose.ui.text.TextStyle(color = com.nothingmaps.core.ui.theme.NColors.amarillo, fontSize = 10.sp),
            modifier = Modifier
                .align(androidx.compose.ui.Alignment.CenterStart)
                .background(com.nothingmaps.core.ui.theme.NColors.negro)
                .padding(6.dp),
        )
    }
    }

}

/** Sustituto estatico del mapa para las capturas Robolectric/Roborazzi en JVM (D-14): el mapa no pinta ahi. */
@Composable
fun MapPreviewImage(res: Int, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop,
    )
}

/**
 * Listeners de toque del móvil: se registran una sola vez (en `getMapAsync`) y leen los callbacks actuales de [state].
 * Prioridad del toque (plan-guardados §2.6): marcador propio > guardado > ruta alternativa > POI. Una pulsación larga
 * sobre un marcador o un guardado es tocarlo (no pone otro punto encima).
 */
private fun wireListeners(map: MapLibreMap, state: NothingMapState, mapView: MapView) {
    map.addOnMapClickListener { latLng ->
        val screenPoint = map.projection.toScreenLocation(latLng)
        if (tapMarker(map, state, mapView, screenPoint)) return@addOnMapClickListener true
        // La línea es fina: se busca en un cuadrado de ±24 dp alrededor del toque.
        val slop = 24f * mapView.resources.displayMetrics.density
        val hitBox = android.graphics.RectF(screenPoint.x - slop, screenPoint.y - slop, screenPoint.x + slop, screenPoint.y + slop)
        val routeId = map.queryRenderedFeatures(hitBox, *ALT_ROUTE_LAYERS).firstOrNull()?.getStringProperty("id")
        if (routeId != null) {
            state.onRouteClick?.invoke(routeId)
            return@addOnMapClickListener true
        }
        val poi = map.queryRenderedFeatures(screenPoint, *POI_CLICK_LAYERS).firstOrNull()?.let(::mapPoiFromFeature)
        if (poi != null) {
            state.onPoiClick?.invoke(poi)
            return@addOnMapClickListener true
        }
        false
    }
    map.addOnMapLongClickListener { latLng ->
        if (tapMarker(map, state, mapView, map.projection.toScreenLocation(latLng))) return@addOnMapLongClickListener true
        state.onLongPress?.invoke(latLng.toDomain())
        true
    }
    // El gesto que deja de seguir (OnCameraMoveStarted por gesto) lo registra NothingMapState.attach.
    mapView.setOnTouchListener(DestinationDragTouchListener(map, state, mapView))
}

/** Marcador propio o guardado a ±16 dp de [screenPoint] con su callback puesto: lo avisa y devuelve true. */
private fun tapMarker(map: MapLibreMap, state: NothingMapState, mapView: MapView, screenPoint: PointF): Boolean {
    val slop = MARKER_TOUCH_DP * mapView.resources.displayMetrics.density
    val box = android.graphics.RectF(screenPoint.x - slop, screenPoint.y - slop, screenPoint.x + slop, screenPoint.y + slop)
    state.onUserMarkerClick?.let { onClick ->
        val id = map.queryRenderedFeatures(box, *USER_MARKER_LAYERS).firstNotNullOfOrNull { it.getStringProperty("id") }
        if (id != null) {
            onClick(id)
            return true
        }
    }
    state.onSavedPlaceClick?.let { onClick ->
        val id = map.queryRenderedFeatures(box, *SAVED_LAYERS).firstNotNullOfOrNull { it.getStringProperty("id") }
        if (id != null) {
            onClick(id)
            return true
        }
    }
    return false
}

private fun mapPoiFromFeature(feature: Feature): MapPoi? {
    val point = feature.geometry() as? Point ?: return null
    val osmClass = feature.getStringProperty("class")
    val osmSubclass = feature.getStringProperty("subclass")
    return MapPoi(
        name = feature.getStringProperty("name") ?: "",
        position = LatLng(point.latitude(), point.longitude()),
        osmClass = osmClass ?: "",
        osmSubclass = osmSubclass,
        category = poiCategoryFor(osmClass, osmSubclass),
    )
}

private fun org.maplibre.android.geometry.LatLng.toDomain(): LatLng = LatLng(latitude, longitude)

/**
 * Arrastre del pin de destino (`MapMarkers.destinationDraggable`, brief §7.3): se registra sobre el
 * `MapView` para interceptar el toque antes que los gestos de MapLibre (D-22 no lo cubre; no hay
 * marcador arrastrable nativo en el SDK). Si el `ACTION_DOWN` cae lejos del pin, no consume nada y
 * el mapa sigue con sus gestos normales.
 */
private class DestinationDragTouchListener(
    private val map: MapLibreMap,
    private val state: NothingMapState,
    mapView: MapView,
) : View.OnTouchListener {
    private var dragging = false
    private val slopPx = DRAG_TOUCH_SLOP_DP * mapView.pixelRatio

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        if (!state.destinationDraggable) return false
        val destination = state.destinationPosition ?: return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val destScreen = map.projection.toScreenLocation(destination.toMapLibre())
                dragging = hypot((event.x - destScreen.x).toDouble(), (event.y - destScreen.y).toDouble()) <= slopPx
                dragging
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                state.updateDraggedDestination(map.projection.fromScreenLocation(PointF(event.x, event.y)).toDomain())
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                dragging = false
                val newPosition = map.projection.fromScreenLocation(PointF(event.x, event.y)).toDomain()
                state.updateDraggedDestination(newPosition)
                state.onDestinationDragged?.invoke(newPosition)
                true
            }
            else -> false
        }
    }
}
