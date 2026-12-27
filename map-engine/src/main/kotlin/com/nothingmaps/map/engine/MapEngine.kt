package com.nothingmaps.map.engine

import android.opengl.GLES30
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.nothingmaps.map.data.Mercator
import com.nothingmaps.map.data.TileId
import com.nothingmaps.map.data.TileStore
import com.nothingmaps.map.engine.skin.MapSkin
import com.nothingmaps.map.engine.skin.MinimapSkin
import com.nothingmaps.map.engine.skin.SkinContext
import com.nothingmaps.map.engine.skin.SkinFrame
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Motor de mapa propio: un hilo GL con su contexto EGL que pinta sobre el [Surface] que se le dé. Sirve igual para
 * el `SurfaceView` del móvil que para la superficie de Android Auto: quien lo use solo tiene que llamar a
 * [setSurface] / [clearSurface], decirle dónde está la cámara y qué ruta y marcadores hay.
 *
 * Todas las funciones públicas se pueden llamar desde cualquier hilo; el estado vive en el hilo GL.
 * Solo se pinta cuando algo cambia (gesto, animación o tesela nueva), no de continuo.
 */
class MapEngine(
    store: TileStore,
    val skin: MapSkin = MinimapSkin(),
) {
    private val builder: TileMeshBuilder = skin.builder
    private val lock = Object()
    private val events = ArrayList<Runnable>()
    private var dirty = false
    private var quit = false

    private class SurfaceRequest(val surface: Surface?, val width: Int, val height: Int, val density: Float)
    private var surfaceRequest: SurfaceRequest? = null
    private var surfaceSerial = 0L
    private var surfaceApplied = 0L

    private val camera = MapCamera()
    private val tiles = TileManager(store, builder) { requestRender() }
    private val egl = EglCore()
    private val route = RouteLayer()
    private val hud = HudLayer()

    val stats = FrameStats()

    /** Se llama (desde el hilo GL) si el motor muere por un error: quien lo use puede dejarlo registrado. */
    @Volatile var onFatal: ((Throwable) -> Unit)? = null

    /**
     * Tope de fotogramas por segundo. Un `SurfaceView` ya va al ritmo de la pantalla; un `TextureView` (el coche) no
     * frena solo y sin tope pintaría cientos de fotogramas por segundo mientras haya animación.
     */
    @Volatile var maxFps = 120

    /** Estado para diagnóstico: teselas en la GPU, pendientes y memoria de geometría. Lo escribe el hilo GL. */
    @Volatile var debugInfo: String = ""
        private set

    /** Contexto dinámico de la skin (hora, clima…) al que hay que llegar. Lo cambia [setSkinContext]. */
    @Volatile private var skinContext = SkinContext()

    // Contexto que se pinta: se acerca al pedido poco a poco, nunca de golpe (solo hilo GL).
    private var ctxAlt = Float.NaN
    private var ctxClouds = 0f
    private var ctxRain = 0f
    private var ctxFog = 0f
    private val rain = RainLayer()

    // ── Cámara (solo hilo GL) ──
    private enum class CamMode { MANUAL, FIT, FREE, DRIVE }
    private var camMode = CamMode.MANUAL
    private var inX = 0.0 // posición pedida, en mercator
    private var inY = 0.0
    private var inBearing = 0.0
    private var inSpeed = 0f
    private var posX = Double.NaN // posición pedida, suavizada fotograma a fotograma
    private var posY = 0.0
    private var inZoomMul = 1.0
    private var carYaw = 0.0
    private var camYaw = 0.0
    private var camH = 45.0
    private var camB = 85.0
    private var camA = 60.0
    private var camFov = 38.0
    private var camFirst = true
    private var pitchTarget: Double? = null

    // ── Marcadores (solo hilo GL): [x mercator, y mercator, rumbo] ──
    private var vehicle: DoubleArray? = null
    private var destination: DoubleArray? = null
    private var hudEnabled = false

    // Animaciones de gestos (solo hilo GL).
    private var flingVx = 0f
    private var flingVy = 0f
    private var zoomLeft = 0.0
    private var zoomFx = 0f
    private var zoomFy = 0f
    private var animating = false
    private var lastFrameNs = 0L
    private var lastLogMs = 0L
    private var workMs = 0f
    private var nextFrameNs = 0L
    private var frameErrors = 0

    private var program = 0
    private var uMvp = 0
    private var uPalette = 0
    private var uLit = 0
    private var uLight = 0
    private var uFogColor = 0
    private var uFog = 0
    private var hazeProgram = 0
    private var uHazeColor = 0
    private var hazeVao = 0
    private val scene = SceneBuffer()
    private val mvp = FloatArray(16)
    private val px = FloatArray(2)
    private val edge = FloatArray(2)

    // Iconos de sitios y logo al parar (solo hilo GL).
    private var stillFor = 0f
    private var logoShown = 0f
    @Volatile private var userLogoPath: String? = null
    @Volatile private var logoX = 46f
    @Volatile private var logoY = 46f

    private val thread = Thread({ loop() }, "MapEngine-GL").apply { start() }

    // ───────────── API ─────────────

    /** Superficie nueva o cambio de tamaño. [density] = píxeles por dp de esa pantalla. */
    fun setSurface(surface: Surface, width: Int, height: Int, density: Float) {
        synchronized(lock) {
            surfaceRequest = SurfaceRequest(surface, width, height, density)
            surfaceSerial++
            lock.notifyAll()
        }
    }

    /**
     * La superficie va a destruirse. No vuelve hasta que el hilo GL la ha soltado (o pasa 1 s), porque tras
     * `surfaceDestroyed` / `onSurfaceDestroyed` ya no se puede pintar en ella.
     */
    fun clearSurface() {
        synchronized(lock) {
            surfaceRequest = SurfaceRequest(null, 0, 0, 1f)
            val serial = ++surfaceSerial
            lock.notifyAll()
            val deadline = SystemClock.uptimeMillis() + 1000
            while (surfaceApplied < serial && !quit && thread.isAlive) {
                val left = deadline - SystemClock.uptimeMillis()
                if (left <= 0) break
                lock.wait(left)
            }
        }
    }

    /** Cámara libre de pruebas (zoom de mapa clásico). [pitch] null = la inclinación propia de la skin. */
    fun setCamera(lat: Double, lon: Double, zoom: Double, bearing: Double = 0.0, pitch: Double? = null) = post {
        stopAnimations()
        camMode = CamMode.MANUAL
        camera.distanceOverride = null
        camera.centerX = Mercator.xOfLon(lon)
        camera.centerY = Mercator.yOfLat(lat)
        camera.zoom = zoom
        camera.bearing = bearing
        camera.pitch = pitch ?: skin.defaultPitch
        camera.fovDeg = skin.defaultFov
        pitchTarget = null
    }

    /**
     * Encuadre cenital dictado desde fuera (vista previa de rutas): centro, zoom y rumbo tal cual, sin inclinación.
     * ([offsetXPx], [offsetYPx]) = dónde cae el punto mirado respecto al centro de la superficie.
     */
    fun fitCamera(lat: Double, lon: Double, zoom: Double, bearing: Double, offsetXPx: Float, offsetYPx: Float, pitch: Double = 0.0) = post {
        stopAnimations()
        camMode = CamMode.FIT
        camera.distanceOverride = null
        camera.fovDeg = skin.defaultFov
        camera.centerX = Mercator.xOfLon(lon)
        camera.centerY = Mercator.yOfLat(lat)
        camera.zoom = zoom
        camera.bearing = bearing
        camera.focusOffsetX = offsetXPx
        camera.focusOffsetY = offsetYPx
        pitchTarget = pitch
        camFirst = true
    }

    /**
     * Cámara de la skin siguiendo al vehículo (brief §4.5, valores del prototipo): se coloca detrás y por encima de
     * ([lat], [lon]) mirando un poco por delante, sube y abre el campo con [speedMps] y se acerca en los cruces.
     * El mapa sigue a [bearingDeg] con retardo y la flecha gira dentro de su círculo la diferencia.
     * [zoomMul] = ajuste manual (1 = normal, < 1 más cerca). Hay que llamarla cada vez que cambie la posición.
     */
    fun driveCamera(lat: Double, lon: Double, bearingDeg: Double, speedMps: Float, zoomMul: Double, offsetXPx: Float, offsetYPx: Float) = post {
        if (camMode != CamMode.DRIVE) {
            if (camMode == CamMode.MANUAL || camMode == CamMode.FIT) camFirst = true
            carYaw = bearingDeg
            if (camFirst) camYaw = bearingDeg
        }
        camMode = CamMode.DRIVE
        inX = Mercator.xOfLon(lon)
        inY = Mercator.yOfLat(lat)
        inBearing = bearingDeg
        inSpeed = speedMps
        inZoomMul = zoomMul.coerceIn(0.35, 4.0)
        camera.focusOffsetX = offsetXPx
        camera.focusOffsetY = offsetYPx
        pitchTarget = null
    }

    /** Como [driveCamera] pero mirando al punto que se pida (el usuario ha movido el mapa): sin adelanto ni retardo. */
    fun freeCamera(lat: Double, lon: Double, bearingDeg: Double, zoomMul: Double, offsetXPx: Float, offsetYPx: Float) = post {
        if (camMode == CamMode.MANUAL || camMode == CamMode.FIT) camFirst = true
        camMode = CamMode.FREE
        inX = Mercator.xOfLon(lon)
        inY = Mercator.yOfLat(lat)
        inBearing = bearingDeg
        inSpeed = 0f
        inZoomMul = zoomMul.coerceIn(0.35, 8.0)
        camera.focusOffsetX = offsetXPx
        camera.focusOffsetY = offsetYPx
        pitchTarget = null
    }

    /** Rutas a pintar (vacío = ninguna). */
    fun setRoutes(routes: List<RouteSpec>) = post { route.setRoutes(routes) }

    /** Color de la ruta (`0xRRGGBB`): cambia con una transición de ~0,3 s. */
    fun setRouteColor(rgb: Int) = post { route.setVariantColor(rgb, immediate = !route.hasRoutes) }

    /** Dónde está el vehículo y hacia dónde mira (null = no se pinta la flecha). */
    fun setVehicle(lat: Double?, lon: Double?, bearingDeg: Double) = post {
        vehicle = if (lat == null || lon == null) null else doubleArrayOf(Mercator.xOfLon(lon), Mercator.yOfLat(lat), bearingDeg)
    }

    /** Destino (waypoint); null = ninguno. */
    fun setDestination(lat: Double?, lon: Double?) = post {
        destination = if (lat == null || lon == null) null else doubleArrayOf(Mercator.xOfLon(lon), Mercator.yOfLat(lat))
    }

    /** `logo.png` del usuario para el icono que sale al parar (null = el de fábrica). Hay que darlo antes de pintar. */
    fun setUserLogo(path: String?) {
        userLogoPath = path
    }

    /** Dónde va el icono de parado, en píxeles lógicos desde la esquina superior izquierda del panel. */
    fun setLogoAnchor(x: Float, y: Float) {
        logoX = x
        logoY = y
    }

    /** Marco del panel, flecha, waypoint y brújula en 2D encima del mapa. */
    fun setHudEnabled(enabled: Boolean) = post { hudEnabled = enabled }

    /** Arrastre del dedo en píxeles (positivo = hacia la derecha / hacia abajo). */
    fun scrollBy(dxPx: Float, dyPx: Float) = post {
        flingVx = 0f; flingVy = 0f
        camera.panByPixels(dxPx, dyPx)
    }

    /** Inercia al soltar: velocidad del dedo en píxeles por segundo. */
    fun fling(vxPx: Float, vyPx: Float) = post {
        flingVx = vxPx
        flingVy = vyPx
    }

    /** Pellizco: [factor] > 1 acerca. El punto bajo ([fx], [fy]) no se mueve. */
    fun scaleBy(factor: Float, fx: Float, fy: Float) = post {
        zoomLeft = 0.0
        camera.zoomBy(factor, fx, fy)
    }

    /** Zoom animado de [levels] niveles (doble toque, botones +/−) alrededor de ([fx], [fy]). */
    fun zoomAnimated(levels: Double, fx: Float, fy: Float) = post {
        zoomLeft += levels
        zoomFx = fx
        zoomFy = fy
    }

    fun rotateBy(degrees: Double) = post { camera.bearing += degrees }

    /** Hora solar, clima, etc. con los que la skin calcula su paleta. */
    fun setSkinContext(ctx: SkinContext) {
        skinContext = ctx
        requestRender()
    }

    fun requestRender() {
        synchronized(lock) {
            dirty = true
            lock.notifyAll()
        }
    }

    /** Para el hilo y libera todo. El motor no se puede volver a usar. */
    fun destroy() {
        synchronized(lock) {
            quit = true
            lock.notifyAll()
        }
        tiles.shutdown()
    }

    private fun post(block: () -> Unit) {
        synchronized(lock) {
            events.add(Runnable(block))
            dirty = true
            lock.notifyAll()
        }
    }

    // ───────────── Hilo GL ─────────────

    private fun loop() {
        try {
            egl.init()
            val batch = ArrayList<Runnable>()
            while (true) {
                var req: SurfaceRequest? = null
                var serial = 0L
                synchronized(lock) {
                    while (!quit && surfaceRequest == null && events.isEmpty() && !(egl.hasSurface && (dirty || animating))) {
                        lock.wait()
                    }
                    if (quit) return
                    req = surfaceRequest
                    serial = surfaceSerial
                    surfaceRequest = null
                    batch.addAll(events)
                    events.clear()
                    dirty = false
                }
                req?.let { r ->
                    applySurface(r)
                    synchronized(lock) {
                        surfaceApplied = serial
                        lock.notifyAll()
                    }
                }
                for (e in batch) e.run()
                batch.clear()
                if (!egl.hasSurface) continue
                // Un fotograma que falla se salta (y se reintenta); solo si fallan varios seguidos se da el motor por
                // muerto, y entonces quien lo usa vuelve al mapa normal ([onFatal]). Nunca se cierra la app por esto.
                try {
                    frame()
                    frameErrors = 0
                } catch (e: InterruptedException) {
                    throw e
                } catch (e: Throwable) {
                    frameErrors++
                    Log.w(TAG, "fotograma fallido ($frameErrors seguidos): ${e.javaClass.simpleName}: ${e.message}")
                    // Sin memoria: se suelta toda la geometría (se volverá a pedir la que se vea) para tener margen.
                    if (e is OutOfMemoryError) runCatching { tiles.dropGpu(contextAlive = true) }
                    if (frameErrors >= MAX_FRAME_ERRORS) throw e
                    synchronized(lock) { dirty = true }
                }
            }
        } catch (e: InterruptedException) {
            // cierre
        } catch (e: Throwable) {
            Log.e(TAG, "el hilo GL ha muerto", e)
            runCatching { onFatal?.invoke(e) }
        } finally {
            runCatching { tiles.dropGpu(contextAlive = egl.hasSurface) }
            runCatching { egl.release() }
            synchronized(lock) {
                quit = true
                lock.notifyAll()
            }
        }
    }

    private fun applySurface(r: SurfaceRequest) {
        if (r.surface == null) {
            egl.releaseSurface()
            return
        }
        if (!egl.setSurface(r.surface)) {
            Log.w(TAG, "la superficie no vale (¿ya destruida?)")
            return
        }
        camera.setViewport(r.width, r.height, r.density)
        if (program == 0) {
            program = GlUtil.program(VS, FS)
            uMvp = GLES30.glGetUniformLocation(program, "uMvp")
            uPalette = GLES30.glGetUniformLocation(program, "uPalette")
            uLit = GLES30.glGetUniformLocation(program, "uLit")
            uLight = GLES30.glGetUniformLocation(program, "uLight")
            uFogColor = GLES30.glGetUniformLocation(program, "uFogColor")
            uFog = GLES30.glGetUniformLocation(program, "uFog")
            hazeProgram = GlUtil.program(HAZE_VS, HAZE_FS)
            uHazeColor = GLES30.glGetUniformLocation(hazeProgram, "uColor")
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0)
            hazeVao = ids[0]
            if (camMode == CamMode.MANUAL) camera.fovDeg = skin.defaultFov
            Log.i(TAG, "GL listo: ${GLES30.glGetString(GLES30.GL_RENDERER)} · ${GLES30.glGetString(GLES30.GL_VERSION)} · MSAA ${egl.samples} · skin ${skin.id}")
        }
        lastFrameNs = 0L
        synchronized(lock) { dirty = true }
    }

    private fun stopAnimations() {
        flingVx = 0f; flingVy = 0f; zoomLeft = 0.0
    }

    /** Avanza inercia y zoom animado. Devuelve true si queda animación para el fotograma siguiente. */
    private fun stepAnimations(dt: Float): Boolean {
        var more = false
        if (hypot(flingVx, flingVy) > 20f) {
            camera.panByPixels(flingVx * dt, flingVy * dt)
            val k = exp(-dt * 4.5f)
            flingVx *= k
            flingVy *= k
            more = true
        } else {
            flingVx = 0f; flingVy = 0f
        }
        if (abs(zoomLeft) > 0.002) {
            val step = zoomLeft * (1.0 - exp(-dt * 12.0))
            camera.zoomBy(2.0.pow(step).toFloat(), zoomFx, zoomFy)
            zoomLeft -= step
            more = true
        } else {
            zoomLeft = 0.0
        }
        pitchTarget?.let { target ->
            val diff = target - camera.pitch
            if (abs(diff) > 0.05) {
                camera.pitch += diff * (1.0 - exp(-dt * 5.0))
                more = true
            } else {
                camera.pitch = target
            }
        }
        return more
    }

    private fun angDiff(from: Double, to: Double): Double {
        var d = (to - from) % 360.0
        if (d > 180.0) d -= 360.0
        if (d < -180.0) d += 360.0
        return d
    }

    /**
     * Cámara del prototipo (`step()` de minimapa/app.js), con sus unidades tratadas como metros: altura H, distancia
     * por detrás B y adelanto de la mirada A en función de la velocidad y de lo cerca que esté el giro, todo
     * suavizado a 1,6 /s; el rumbo del coche se suaviza a 10 /s y el de la cámara lo sigue a 2,2 /s.
     */
    private fun stepSkinCamera(dt: Float, carS: Float?): Boolean {
        if (camMode != CamMode.DRIVE && camMode != CamMode.FREE) return false
        val drive = camMode == CamMode.DRIVE
        var moving = false
        // La posición llega a saltos (la navegación la da unas pocas veces por segundo): se sigue con un filtro
        // suave para que el mapa se deslice en vez de avanzar a tirones. Un salto grande se toma tal cual.
        val mpuIn = Mercator.metersPerUnit(inY)
        val gap = if (posX.isNaN()) Double.MAX_VALUE else hypot((inX - posX) * mpuIn, (inY - posY) * mpuIn)
        if (camFirst || gap > 250.0 * inZoomMul.coerceAtLeast(1.0)) {
            posX = inX
            posY = inY
        } else {
            // Siguiendo al vehículo, un filtro tranquilo; con el dedo arrastrando, uno más vivo (que no parezca goma).
            val kp = 1.0 - exp(-dt * (if (drive) 7.0 else 16.0))
            posX += (inX - posX) * kp
            posY += (inY - posY) * kp
            if (gap > 0.03) moving = true
        }
        if (drive) {
            carYaw += angDiff(carYaw, inBearing) * min(1.0, dt * 10.0)
            val lag = angDiff(camYaw, carYaw)
            camYaw += lag * min(1.0, dt * 2.2)
            if (abs(lag) > 0.08 || abs(angDiff(carYaw, inBearing)) > 0.08) moving = true
        } else {
            carYaw = inBearing
            camYaw = inBearing
        }
        val sp = if (drive) inSpeed.toDouble() else 0.0
        val turnDist = if (drive && carS != null) route.nextTurnAhead(carS) else null
        val turn = if (turnDist != null) (1.0 - (turnDist - 6.0) / 40.0).coerceIn(0.0, 1.0) else 0.0
        val z = inZoomMul
        // Cámara de persecución, como el minimapa de referencia: baja y lejos por DETRÁS de la flecha, mirando casi
        // horizontal (≈73° desde el cenit: el horizonte queda arriba, tapado por la bruma), con la flecha hacia el
        // 78 % de alto. Mantiene la dinámica del prototipo: sube y se aleja con la velocidad y se acerca en los giros.
        val tH = (45.0 + sp * 0.7 - turn * 6.0) * z
        val tB = (85.0 + sp * 1.2 - turn * 12.0) * z
        val tA = (60.0 + sp * 0.5) * z
        val tF = 38.0 + sp * 0.18
        val r = if (camFirst) 1.0 else min(1.0, dt * 1.6)
        if (abs(tH - camH) > 0.05 || abs(tB - camB) > 0.05 || abs(tA - camA) > 0.05 || abs(tF - camFov) > 0.02) moving = true
        camH += (tH - camH) * r
        camB += (tB - camB) * r
        camA += (tA - camA) * r
        camFov += (tF - camFov) * r
        camFirst = false

        val yaw = Math.toRadians(camYaw)
        val mpu = mpuIn
        // El punto mirado va A metros por delante del coche; el ojo queda B por detrás y H por encima. Con el mapa
        // movido a mano se mira al punto pedido, con la misma inclinación.
        val lead = if (drive) camA else 0.0
        val reach = if (drive) camB + camA else (camB + camA) * 0.75
        camera.centerX = posX + sin(yaw) * lead / mpu
        camera.centerY = posY - cos(yaw) * lead / mpu
        camera.bearing = camYaw
        camera.pitch = Math.toDegrees(atan2(reach, camH))
        camera.distanceOverride = hypot(reach, camH)
        camera.fovDeg = camFov
        return moving
    }

    private val ideal = ArrayList<TileId>()
    private val fallback = ArrayList<GpuTile>()
    private val drawList = ArrayList<GpuTile>()

    private fun frame() {
        val nowNs = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.05f)
        val continuous = lastFrameNs != 0L && nowNs - lastFrameNs < 100_000_000L
        if (continuous) stats.add((nowNs - lastFrameNs) / 1e6f)
        lastFrameNs = nowNs
        val nowMs = SystemClock.uptimeMillis()
        val frameNo = stats.frames

        // Transiciones interpoladas (brief §2.5): el clima a ~0,9 /s como el prototipo; la hora, en unos 2 s.
        val want = skinContext
        var ctxMoving = false
        if (ctxAlt.isNaN()) {
            ctxAlt = want.sunAltitudeDeg; ctxClouds = want.clouds; ctxRain = want.rain; ctxFog = want.fogginess
        } else {
            val kw = min(1f, dt * 0.9f)
            val ka = min(1f, dt * 1.6f)
            if (abs(want.sunAltitudeDeg - ctxAlt) > 0.02f) { ctxAlt += (want.sunAltitudeDeg - ctxAlt) * ka; ctxMoving = true } else ctxAlt = want.sunAltitudeDeg
            if (abs(want.clouds - ctxClouds) > 0.003f) { ctxClouds += (want.clouds - ctxClouds) * kw; ctxMoving = true } else ctxClouds = want.clouds
            if (abs(want.rain - ctxRain) > 0.003f) { ctxRain += (want.rain - ctxRain) * kw; ctxMoving = true } else ctxRain = want.rain
            if (abs(want.fogginess - ctxFog) > 0.003f) { ctxFog += (want.fogginess - ctxFog) * kw; ctxMoving = true } else ctxFog = want.fogginess
        }
        val f = skin.frame(SkinContext(ctxAlt, want.sunRising, ctxClouds, ctxRain, ctxFog))
        camera.farFactor = (f.fogFar * 1.15).coerceAtLeast(2.0)

        // Vehículo que se pinta: en seguimiento, la posición de la cámara (suave); si no, la última conocida.
        val veh = vehicle
        val smooth = camMode == CamMode.DRIVE && !posX.isNaN()
        val vehX = if (smooth) posX else if (camMode == CamMode.DRIVE) inX else veh?.get(0)
        val vehY = if (smooth) posY else if (camMode == CamMode.DRIVE) inY else veh?.get(1)
        val hasVehicle = veh != null && vehX != null && vehY != null
        val carS = if (hasVehicle && camMode != CamMode.FIT) route.progressOf(vehX!!, vehY!!, 60f) else null

        var more = stepAnimations(dt)
        if (stepSkinCamera(dt, carS)) more = true
        if (route.stepColor(dt)) more = true
        if (ctxMoving || f.rain > 0.004f) more = true // la lluvia cae de continuo
        // Logo al parar (brief §4.4): a menos de 1,5 km/h durante más de 1 s; se va al arrancar. Transición de 0,45 s.
        val stopped = camMode == CamMode.DRIVE && hasVehicle && inSpeed < 0.42f
        stillFor = if (stopped) stillFor + dt else 0f
        val logoTarget = if (stillFor > 1f) 1f else 0f
        if (logoShown != logoTarget) {
            logoShown = (logoShown + (if (logoTarget > logoShown) dt else -dt) / 0.45f).coerceIn(0f, 1f)
            more = true
        } else if (stopped && stillFor <= 1f) {
            more = true // hay que seguir contando hasta que pase el segundo
        }
        animating = more
        camera.update()

        val z = camera.tileZoom(MAX_DATA_ZOOM)
        ideal.clear()
        ideal.addAll(camera.visibleTiles(z, MAX_VISIBLE_TILES))
        tiles.request(ideal, nowMs)
        tiles.uploadReady(UPLOAD_BYTES_PER_FRAME, nowMs, frameNo)
        if (tiles.hasResults) synchronized(lock) { dirty = true } // quedó algo por subir: otro fotograma

        // Lo que falte del nivel ideal se tapa con la tesela más cercana de niveles superiores que ya esté lista.
        fallback.clear()
        drawList.clear()
        for (id in ideal) {
            val t = tiles.get(id)
            if (t != null) {
                t.lastUsedFrame = frameNo
                drawList.add(t)
                continue
            }
            for (up in 1..5) {
                val a = id.ancestor(up) ?: break
                val at = tiles.get(a) ?: continue
                at.lastUsedFrame = frameNo
                if (at !in fallback) fallback.add(at)
                break
            }
        }

        // Con desenfoque, el mapa se pinta primero fuera de pantalla, a resolución completa.
        val blurred = f.blur > 0f
        if (blurred) {
            scene.begin((camera.widthPx * SCENE_SCALE).toInt().coerceAtLeast(16), (camera.heightPx * SCENE_SCALE).toInt().coerceAtLeast(16))
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, camera.widthPx, camera.heightPx)
        }
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glStencilMask(0xFF)
        GLES30.glClearColor(f.fog[0], f.fog[1], f.fog[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT or GLES30.GL_STENCIL_BUFFER_BIT)
        GLES30.glUseProgram(program)
        GLES30.glUniform4fv(uPalette, SkinFrame.MAX_MATERIALS, f.palette, 0)
        GLES30.glUniform1i(uLit, skin.litMaterials)
        GLES30.glUniform2f(uLight, f.ambient, f.directional)
        GLES30.glUniform3f(uFogColor, f.fog[0], f.fog[1], f.fog[2])
        // La niebla va en múltiplos de la distancia de la cámara en reposo; con el zoom manual se aleja a la vez.
        val fogUnit = if (camMode == CamMode.DRIVE || camMode == CamMode.FREE) (SKIN_CAMERA_DISTANCE * inZoomMul).toFloat() else camera.distance.toFloat()
        // Solo tiene sentido con la cámara inclinada; en cenital se aleja hasta no verse.
        val fogOn = camera.pitch > 1.0
        val fogNear = if (fogOn) f.fogNear * fogUnit else 1e9f
        val fogFar = if (fogOn) f.fogFar * fogUnit else 2e9f
        GLES30.glUniform2f(uFog, fogNear, fogFar)

        if (fallback.isNotEmpty()) {
            fallback.sortBy { it.id.z }
            drawPasses(fallback, stencilBase = 0)
        }
        drawPasses(drawList, stencilBase = 64)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)

        route.draw(camera, carS, fogFar * 0.85f, f.routeGlow)
        if (blurred) scene.present(camera.widthPx, camera.heightPx, f.blur * hud.scaleFor(camera.widthPx) * SCENE_SCALE)
        if (fogOn) rain.draw(camera, f.rain, dt)

        if (fogOn && f.hazeTop > 0f) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glUseProgram(hazeProgram)
            GLES30.glUniform3f(uHazeColor, f.fog[0], f.fog[1], f.fog[2])
            GLES30.glBindVertexArray(hazeVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            GLES30.glBindVertexArray(0)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        if (hudEnabled) drawHud(f, hasVehicle, vehX, vehY, veh)

        tiles.evict(frameNo)
        debugInfo = "%s · z%.2f · teselas %d/%d · pend. %d · GPU %.1f MB".format(
            camMode.name, camera.zoom, drawList.size, ideal.size, tiles.pendingCount, tiles.gpuBytes / 1048576f,
        )

        if (!egl.swap()) {
            Log.w(TAG, "eglSwapBuffers falló: se suelta la superficie")
            egl.releaseSurface()
            return
        }
        // Lo que ha costado de verdad este fotograma (sin la espera del tope): media móvil para el registro.
        workMs += ((System.nanoTime() - nowNs) / 1e6f - workMs) * 0.1f
        // Ritmo por reloj absoluto: cada fotograma sale a su hora aunque el anterior tardara un poco más o menos
        // (esperar «lo que sobra» iba acumulando desfase y se notaba como microtirones).
        val budgetNs = 1_000_000_000L / maxFps.coerceIn(10, 240)
        val now2 = System.nanoTime()
        nextFrameNs = if (nextFrameNs == 0L || now2 - nextFrameNs > budgetNs * 3) now2 + budgetNs else nextFrameNs + budgetNs
        val leftNs = nextFrameNs - now2
        if (leftNs > 200_000L) java.util.concurrent.locks.LockSupport.parkNanos(leftNs)
        if (nowMs - lastLogMs > 2000) {
            lastLogMs = nowMs
            val s = stats.summary()
            Log.d(TAG, "fotogramas: p50 %.1f ms · p95 %.1f ms · máx %.1f ms · trabajo %.1f ms · %s".format(s.p50, s.p95, s.max, workMs, debugInfo))
        }
    }

    /** Marco, waypoint, brújula y flecha, en ese orden (como los `z-index` del prototipo). */
    private fun drawHud(f: SkinFrame, hasVehicle: Boolean, vehX: Double?, vehY: Double?, veh: DoubleArray?) {
        hud.begin(camera.widthPx, camera.heightPx)
        hud.frame(f.bgA, f.bgB, f.gloss)
        val panel = hud.panel
        // «Yo» para anclar al borde: la flecha si se ve; si no, el punto del prototipo (centro, 60 % de alto).
        var meX = (panel[0] + panel[2]) / 2f + camera.focusOffsetX
        var meY = panel[1] + (panel[3] - panel[1]) * 0.6f
        if (hasVehicle) {
            camera.project(camera.eastOf(vehX!!), camera.northOf(vehY!!), 0.3f, px)
            meX = px[0]
            meY = px[1]
        }
        destination?.let { d ->
            val front = camera.project(camera.eastOf(d[0]), camera.northOf(d[1]), 0.3f, px)
            hud.clampToEdge(px[0], px[1], !front, meX, meY, 2f, edge)
            hud.waypoint(edge[0], edge[1], route.currentColor)
        }
        drawPois(meX, meY)
        // La N recorre el borde según hacia dónde quede el norte.
        val b = Math.toRadians(camera.bearing)
        val nx = (panel[0] + panel[2]) / 2f
        val ny = panel[1] + (panel[3] - panel[1]) * 0.6f
        val ddx = -sin(b).toFloat()
        val ddy = -cos(b).toFloat()
        val tx = if (abs(ddx) > 1e-4f) ((panel[2] - panel[0]) / 2f) / abs(ddx) else 1e9f
        val ty = if (abs(ddy) > 1e-4f) (if (ddy < 0f) ny - panel[1] else panel[3] - ny) / abs(ddy) else 1e9f
        val t = min(tx, ty)
        hud.north(nx + ddx * t, ny + ddy * t)
        if (hasVehicle) {
            val heading = if (camMode == CamMode.DRIVE) carYaw else veh!![2]
            hud.player(meX, meY, Math.toRadians(angDiff(camera.bearing, heading)).toFloat())
        }
        hud.end()
    }

    /** Un sitio preseleccionado: posición en mercator y su icono (null = punto blanco). */
    private class Pick(val mx: Double, val my: Double, val icon: PoiIcon?, var d2: Float)
    private val picks = ArrayList<Pick>()
    private val pickPool = ArrayList<Pick>()
    private var picksAtFrame = -1000L
    private var picksAtX = 0.0
    private var picksAtY = 0.0
    private val shownX = FloatArray(MAX_ICONS + MAX_EDGE_ICONS + MAX_DOTS)
    private val shownY = FloatArray(MAX_ICONS + MAX_EDGE_ICONS + MAX_DOTS)
    private val shownIcon = arrayOfNulls<PoiIcon>(MAX_ICONS + MAX_EDGE_ICONS + MAX_DOTS)

    /**
     * Preselección de sitios cercanos, ordenados por prioridad (importantes, con icono, puntos) y distancia. Recorre
     * todos los sitios de las teselas a la vista, que en un pueblo son miles: por eso NO se hace en cada fotograma,
     * solo unas cuantas veces por segundo o cuando la cámara se ha movido bastante. Era lo que tiraba los fps.
     */
    private fun pickPois(frameNo: Long) {
        val mpu = camera.metersPerUnit
        val moved = hypot((camera.centerX - picksAtX) * mpu, (camera.centerY - picksAtY) * mpu)
        if (frameNo - picksAtFrame < PICK_EVERY_FRAMES && moved < camera.distance * 0.25) return
        picksAtFrame = frameNo
        picksAtX = camera.centerX
        picksAtY = camera.centerY
        picks.clear()
        val first = drawList.firstOrNull() ?: return
        val n = (1 shl first.id.z).toDouble()
        val reach = (camera.distance * 3.2).let { it * it }.toFloat()
        for (t in drawList) {
            if (t.pois.isEmpty()) continue
            val east0 = camera.eastOf(t.id.x / n)
            val north0 = camera.northOf(t.id.y / n)
            val k = mpu / n / TileMesh.EXTENT
            for (p in t.pois) {
                val e = east0 + p.x * k
                val no = north0 - p.y * k
                val d2 = (e * e + no * no).toFloat()
                // Los importantes se guardan aunque estén lejos: se anclan al borde.
                if (d2 > reach && !(p.icon?.important == true && d2 < reach * 9f)) continue
                picks.add(Pick((t.id.x + p.x / TileMesh.EXTENT) / n, (t.id.y + p.y / TileMesh.EXTENT) / n, p.icon, d2))
            }
        }
        picks.sortWith(PICK_ORDER)
        // Con los primeros de cada clase sobra para llenar la pantalla.
        while (picks.size > MAX_PICKS) picks.removeAt(picks.size - 1)
    }

    /**
     * Iconos de sitios cercanos (brief §4.4 y §6.1): como mucho 12 dentro de la vista, primero los importantes y
     * luego los más cercanos; no se solapan (gana el de más prioridad). Los importantes que quedan fuera se anclan
     * al borde. Los sitios sin icono propio salen como puntos blancos. Por fotograma solo se proyectan los
     * preseleccionados ([pickPois]) y no se reserva memoria.
     */
    private fun drawPois(meX: Float, meY: Float) {
        pickPois(stats.frames)
        val panel = hud.panel
        val m = 16f * hud.scale
        val gapIcon = 38f * hud.scale
        val gapDot = 22f * hud.scale
        var count = 0
        var icons = 0
        var dots = 0
        var edges = 0
        var parkings = 0
        var trams = 0
        for (i in 0 until picks.size) {
            val c = picks[i]
            val icon = c.icon
            if (icon == null && dots >= MAX_DOTS) continue
            if (icon == PoiIcon.APARCAMIENTO && parkings >= 2) continue // hay muchísimos: como mucho dos
            if (icon == PoiIcon.TRANVIA && trams >= 2) continue // una parada cada pocos metros (Lisboa): igual
            val front = camera.project(camera.eastOf(c.mx), camera.northOf(c.my), 0.3f, px)
            val inside = front && px[0] > panel[0] + m && px[0] < panel[2] - m && px[1] > panel[1] + m && px[1] < panel[3] - m
            var x = px[0]
            var y = px[1]
            if (!inside) {
                if (icon?.important != true || edges >= MAX_EDGE_ICONS) continue
                hud.clampToEdge(px[0], px[1], !front, meX, meY, 0f, edge)
                x = edge[0]
                y = edge[1]
            } else if (icon != null && icons >= MAX_ICONS) {
                continue
            }
            val gap = if (icon != null) gapIcon else gapDot
            if (abs(x - meX) < gap && abs(y - meY) < gap) continue // no tapar la flecha
            var clash = false
            for (j in 0 until count) {
                if (abs(shownX[j] - x) < gap && abs(shownY[j] - y) < gap) { clash = true; break }
            }
            if (clash) continue
            shownX[count] = x
            shownY[count] = y
            shownIcon[count] = icon
            count++
            if (icon == null) dots++ else if (inside) icons++ else edges++
            if (icon == PoiIcon.APARCAMIENTO) parkings++
            if (icon == PoiIcon.TRANVIA) trams++
            if (count == shownX.size) break
        }
        for (j in 0 until count) if (shownIcon[j] == null) hud.dot(shownX[j], shownY[j])
        hud.beginTextures(userLogoPath)
        for (j in 0 until count) shownIcon[j]?.let { hud.icon(shownX[j], shownY[j], it) }
        hud.logo(logoShown, logoX, logoY)
        hud.beginShapes()
    }

    private fun drawPasses(list: List<GpuTile>, stencilBase: Int) {
        val specs = builder.passes
        for (pass in specs.indices) {
            val spec = specs[pass]
            if (spec.depth) {
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
                GLES30.glDepthFunc(GLES30.GL_LEQUAL)
            } else {
                GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            }
            if (spec.blend) {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                // Cada píxel de una pasada translúcida se pinta una sola vez: dos sombras solapadas no se suman.
                GLES30.glEnable(GLES30.GL_STENCIL_TEST)
                GLES30.glStencilFunc(GLES30.GL_NOTEQUAL, stencilBase + pass + 1, 0xFF)
                GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, GLES30.GL_REPLACE)
            } else {
                GLES30.glDisable(GLES30.GL_BLEND)
                GLES30.glDisable(GLES30.GL_STENCIL_TEST)
            }
            for (t in list) {
                val count = t.passCount[pass]
                if (count == 0) continue
                camera.tileMatrix(t.id, mvp)
                GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
                GLES30.glBindVertexArray(t.vao)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, t.passStart[pass], count)
            }
        }
    }

    private companion object {
        const val TAG = "MapEngine"
        /** OpenFreeMap sirve teselas hasta z14; por encima se amplía la de z14. */
        const val MAX_DATA_ZOOM = 14
        /** Fotogramas fallidos seguidos tras los que el motor se da por muerto. */
        const val MAX_FRAME_ERRORS = 3
        const val MAX_VISIBLE_TILES = 24
        const val UPLOAD_BYTES_PER_FRAME = 3 * 1024 * 1024

        /** Distancia de la cámara del prototipo en reposo: hypot(52 + 26, 108). */
        const val SKIN_CAMERA_DISTANCE = 152.0

        const val SCENE_SCALE = 1f
        const val MAX_ICONS = 12
        const val MAX_PICKS = 90
        /** Cada cuántos fotogramas se rehace la preselección de sitios (a 60 fps, cuatro veces por segundo). */
        const val PICK_EVERY_FRAMES = 15L
        val PICK_ORDER = Comparator<Pick> { a, b ->
            val ra = if (a.icon?.important == true) 0 else if (a.icon != null) 1 else 2
            val rb = if (b.icon?.important == true) 0 else if (b.icon != null) 1 else 2
            if (ra != rb) ra - rb else a.d2.compareTo(b.d2)
        }
        const val MAX_EDGE_ICONS = 4
        const val MAX_DOTS = 8

        // El color sale de la paleta de la skin según el material del vértice; solo los materiales marcados en
        // uLit reciben luz. Es la del prototipo: hemisférica (cielo 1, suelo 0xB0 = 0,69) más una direccional desde
        // (−0,4 este, −0,3 norte, 1 arriba), sin recortar. La niebla es lineal con la distancia a la cámara.
        const val VS = """#version 300 es
uniform mat4 uMvp;
uniform vec4 uPalette[16];
uniform int uLit;
uniform vec2 uLight;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aAttr;
out vec4 vColor;
out float vDist;
void main() {
    int m = int(aAttr.w * 127.0 + 0.5);
    vec4 c = uPalette[m];
    if (((uLit >> m) & 1) == 1) {
        // La Y de la tesela va al sur: se invierte para llevar la normal al mundo (X este, Y norte, Z arriba).
        vec3 n = normalize(vec3(aAttr.x, -aAttr.y, aAttr.z));
        vec3 l = normalize(vec3(-0.4, -0.3, 1.0));
        float hemi = mix(0.69, 1.0, n.z * 0.5 + 0.5);
        c.rgb *= uLight.x * hemi + uLight.y * max(dot(n, l), 0.0);
    }
    vColor = c;
    gl_Position = uMvp * vec4(aPos, 1.0);
    vDist = gl_Position.w;
}
"""
        const val FS = """#version 300 es
precision mediump float;
uniform vec3 uFogColor;
uniform vec2 uFog;
in vec4 vColor;
in float vDist;
out vec4 oColor;
void main() {
    float f = clamp((vDist - uFog.x) / (uFog.y - uFog.x), 0.0, 1.0);
    // Curva suave: lo cercano casi limpio y lo lejano fundiéndose poco a poco, sin un muro de niebla.
    f = 1.0 - (1.0 - f) * (1.0 - f);
    oColor = vec4(mix(min(vColor.rgb, 1.0), uFogColor, f * 0.94), vColor.a);
}
"""

        // Bruma de horizonte del prototipo: el color de la niebla al 80 % arriba, al 33 % al 16 % de alto y nada al 38 %.
        const val HAZE_VS = """#version 300 es
out float vY;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)) * 2.0 - 1.0;
    vY = 0.5 - p.y * 0.5;
    gl_Position = vec4(p, 0.0, 1.0);
}
"""
        const val HAZE_FS = """#version 300 es
precision mediump float;
uniform vec3 uColor;
in float vY;
out vec4 oColor;
void main() {
    float a = vY < 0.10 ? mix(0.62, 0.22, vY / 0.10) : mix(0.22, 0.0, clamp((vY - 0.10) / 0.16, 0.0, 1.0));
    oColor = vec4(uColor, a);
}
"""
    }
}
