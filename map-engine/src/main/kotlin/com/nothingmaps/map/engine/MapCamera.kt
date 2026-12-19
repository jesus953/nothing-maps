package com.nothingmaps.map.engine

import android.opengl.Matrix
import com.nothingmaps.map.data.Mercator
import com.nothingmaps.map.data.TileId
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Cámara del motor. Solo la toca el hilo GL.
 *
 * El mundo que ve la GPU es local a la cámara: origen en [centerX]/[centerY] (mercator normalizado, en Double),
 * X = este, Y = norte, Z = arriba, todo en metros. Así los Float de la GPU nunca cargan con coordenadas enormes.
 */
class MapCamera {
    var centerX = Mercator.xOfLon(-3.7035)
    var centerY = Mercator.yOfLat(40.4169)

    /** Zoom con la convención de MapLibre (teselas de 512 px lógicos): a zoom z el mundo mide 512·2^z dp. */
    var zoom = 15.0

    /** Rumbo del mapa en grados, sentido horario desde el norte (0 = norte arriba). */
    var bearing = 0.0

    /** Inclinación en grados: 0 = cenital. */
    var pitch = 0.0

    var fovDeg = 38.0

    /** Desplazamiento en píxeles del punto mirado respecto al centro de la pantalla (derecha / abajo positivos). */
    var focusOffsetX = 0f
    var focusOffsetY = 0f

    /** Hasta dónde se ve con la cámara inclinada, en múltiplos de [distance] (lo fija la niebla de la skin). */
    var farFactor = 4.0

    var widthPx = 1
        private set
    var heightPx = 1
        private set
    var density = 1f
        private set

    val viewProj = FloatArray(16)
    private val view = FloatArray(16)
    private val proj = FloatArray(16)
    private val invViewProj = FloatArray(16)
    private val tmp = FloatArray(16)
    private val shifted = FloatArray(16)

    fun setViewport(width: Int, height: Int, density: Float) {
        widthPx = max(1, width)
        heightPx = max(1, height)
        this.density = if (density > 0f) density else 1f
    }

    /** Metros reales por unidad de mercator en el centro. */
    val metersPerUnit: Double get() = Mercator.metersPerUnit(centerY)

    /** Metros de terreno que ocupa un píxel físico en el centro de la pantalla. */
    val metersPerPixel: Double get() = metersPerUnit / (512.0 * 2.0.pow(zoom)) / density

    /**
     * Distancia fija de la cámara al punto que mira (metros); null = la que corresponde a [zoom]. Con ella puesta,
     * [zoom] se recalcula en [update] para que la elección de teselas y los anchos mínimos sigan cuadrando.
     */
    var distanceOverride: Double? = null

    /** Distancia de la cámara al punto que mira, en metros. */
    val distance: Double get() = distanceOverride ?: (heightPx * metersPerPixel / 2.0 / tan(Math.toRadians(fovDeg) / 2.0))

    fun clamp() {
        zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        pitch = pitch.coerceIn(0.0, 80.0)
        fovDeg = fovDeg.coerceIn(20.0, 70.0)
        centerX -= floor(centerX)
        centerY = centerY.coerceIn(0.02, 0.98)
    }

    fun update() {
        distanceOverride?.let { d ->
            val mpp = 2.0 * d * tan(Math.toRadians(fovDeg) / 2.0) / heightPx
            zoom = ln(metersPerUnit / (512.0 * density * mpp)) / ln(2.0)
        }
        clamp()
        val d = distance
        val b = Math.toRadians(bearing)
        val p = Math.toRadians(pitch)
        val ex = (-sin(b) * sin(p) * d).toFloat()
        val ey = (-cos(b) * sin(p) * d).toFloat()
        val ez = (cos(p) * d).toFloat()
        val ux = (sin(b) * cos(p)).toFloat()
        val uy = (cos(b) * cos(p)).toFloat()
        val uz = sin(p).toFloat()
        Matrix.setLookAtM(view, 0, ex, ey, ez, 0f, 0f, 0f, ux, uy, uz)
        val near = (d * 0.05).toFloat()
        val far = (d * (if (pitch > 1.0) farFactor + 2.0 else 2.0)).toFloat()
        Matrix.perspectiveM(proj, 0, fovDeg.toFloat(), widthPx.toFloat() / heightPx, near, far)
        if (focusOffsetX != 0f || focusOffsetY != 0f) {
            // Traslación en clip space: mueve el punto mirado sin deformar la perspectiva.
            Matrix.setIdentityM(tmp, 0)
            Matrix.translateM(tmp, 0, focusOffsetX * 2f / widthPx, -focusOffsetY * 2f / heightPx, 0f)
            Matrix.multiplyMM(shifted, 0, tmp, 0, proj, 0)
            Matrix.multiplyMM(viewProj, 0, shifted, 0, view, 0)
        } else {
            Matrix.multiplyMM(viewProj, 0, proj, 0, view, 0)
        }
        Matrix.invertM(invViewProj, 0, viewProj, 0)
    }

    /** MVP de una tesela: de unidades de tesela (Y al sur) al clip space. */
    fun tileMatrix(id: TileId, out: FloatArray) {
        val n = (1 shl id.z).toDouble()
        val mpu = metersPerUnit
        var dx = id.x / n - centerX
        // El mundo se repite en X: se elige la copia más cercana a la cámara.
        if (dx > 0.5) dx -= 1.0 else if (dx < -0.5 - 1.0 / n) dx += 1.0
        val tx = (dx * mpu).toFloat()
        val ty = (-(id.y / n - centerY) * mpu).toFloat()
        val s = (mpu / n / TileMesh.EXTENT).toFloat()
        Matrix.setIdentityM(tmp, 0)
        Matrix.translateM(tmp, 0, tx, ty, 0f)
        Matrix.scaleM(tmp, 0, s, -s, 1f)
        Matrix.multiplyMM(out, 0, viewProj, 0, tmp, 0)
    }

    /**
     * Punto del suelo (metros, relativos al centro) bajo el píxel ([sx], [sy]). Si el rayo no toca el suelo
     * (apunta por encima del horizonte) o lo toca muy lejos, se recorta a [maxDist] metros del centro.
     */
    fun groundAt(sx: Float, sy: Float, maxDist: Double, out: DoubleArray) {
        val nx = sx / widthPx * 2f - 1f
        val ny = 1f - sy / heightPx * 2f
        val a = unproject(nx, ny, -1f)
        val bq = unproject(nx, ny, 1f)
        val dz = bq[2] - a[2]
        var gx: Double
        var gy: Double
        val t = if (dz < -1e-6) -a[2] / dz else -1.0
        if (t > 0) {
            gx = a[0] + (bq[0] - a[0]) * t
            gy = a[1] + (bq[1] - a[1]) * t
        } else {
            gx = (bq[0] - a[0]) * 1e6
            gy = (bq[1] - a[1]) * 1e6
        }
        val len = kotlin.math.hypot(gx, gy)
        if (len > maxDist) {
            gx *= maxDist / len
            gy *= maxDist / len
        }
        out[0] = gx
        out[1] = gy
    }

    /**
     * Proyecta un punto del mundo local (metros al este y al norte del centro, [up] de alto) a píxeles de pantalla.
     * Devuelve false si queda detrás de la cámara (en [out] va entonces su posición reflejada, como en el prototipo).
     */
    fun project(east: Double, north: Double, up: Float, out: FloatArray): Boolean {
        vin[0] = east.toFloat(); vin[1] = north.toFloat(); vin[2] = up; vin[3] = 1f
        Matrix.multiplyMV(vout, 0, viewProj, 0, vin, 0)
        val w = vout[3]
        val iw = if (kotlin.math.abs(w) < 1e-5f) 1e5f else 1f / kotlin.math.abs(w)
        out[0] = (vout[0] * iw * 0.5f + 0.5f) * widthPx
        out[1] = (0.5f - vout[1] * iw * 0.5f) * heightPx
        return w > 0f
    }

    /** Metros al este y al norte del centro de un punto en mercator normalizado. */
    fun eastOf(mx: Double): Double {
        var dx = mx - centerX
        if (dx > 0.5) dx -= 1.0 else if (dx < -0.5) dx += 1.0
        return dx * metersPerUnit
    }

    fun northOf(my: Double): Double = -(my - centerY) * metersPerUnit

    private val vin = FloatArray(4)
    private val vout = FloatArray(4)

    private fun unproject(nx: Float, ny: Float, nz: Float): DoubleArray {
        vin[0] = nx; vin[1] = ny; vin[2] = nz; vin[3] = 1f
        Matrix.multiplyMV(vout, 0, invViewProj, 0, vin, 0)
        val w = vout[3].toDouble()
        return doubleArrayOf(vout[0] / w, vout[1] / w, vout[2] / w)
    }

    /** Nivel de tesela que toca pedir para el zoom actual. */
    fun tileZoom(maxDataZoom: Int): Int = min(maxDataZoom, max(0, floor(zoom + 0.35).toInt()))

    /** Teselas del nivel [z] que tocan la pantalla, de la más cercana al centro a la más lejana. */
    fun visibleTiles(z: Int, limit: Int): List<TileId> {
        val maxDist = distance * (if (pitch > 1.0) farFactor else 3.0)
        val g = DoubleArray(2)
        var minX = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val xs = floatArrayOf(0f, w, 0f, w, w / 2f)
        val ys = floatArrayOf(0f, 0f, h, h, h / 2f)
        for (i in xs.indices) {
            groundAt(xs[i], ys[i], maxDist, g)
            minX = min(minX, g[0]); maxX = max(maxX, g[0])
            minY = min(minY, g[1]); maxY = max(maxY, g[1])
        }
        val mpu = metersPerUnit
        val n = 1 shl z
        val x0 = floor((centerX + minX / mpu) * n).toInt()
        val x1 = floor((centerX + maxX / mpu) * n).toInt()
        val y0 = max(0, floor((centerY - maxY / mpu) * n).toInt())
        val y1 = min(n - 1, floor((centerY - minY / mpu) * n).toInt())
        val cx = centerX * n
        val cy = centerY * n
        val out = ArrayList<Pair<Double, TileId>>()
        for (ty in y0..y1) for (tx in x0..x1) {
            val wrapped = ((tx % n) + n) % n
            val ddx = tx + 0.5 - cx
            val ddy = ty + 0.5 - cy
            out.add(ddx * ddx + ddy * ddy to TileId(z, wrapped, ty))
        }
        out.sortBy { it.first }
        return out.asSequence().map { it.second }.distinct().take(limit).toList()
    }

    /** Desplaza el centro lo que mide un arrastre de ([dxPx], [dyPx]) píxeles del dedo. */
    fun panByPixels(dxPx: Float, dyPx: Float) {
        val k = metersPerPixel
        val b = Math.toRadians(bearing)
        // El dedo arrastra el mapa: el centro va en sentido contrario. Pantalla derecha = (cos b, −sin b), arriba = (sin b, cos b).
        val right = -dxPx * k
        val up = dyPx * k
        val east = right * cos(b) + up * sin(b)
        val north = -right * sin(b) + up * cos(b)
        val mpu = metersPerUnit
        centerX += east / mpu
        centerY -= north / mpu
    }

    /** Cambia el zoom por [factor] dejando quieto el punto del mapa bajo el píxel ([fx], [fy]). */
    fun zoomBy(factor: Float, fx: Float, fy: Float) {
        if (factor <= 0f || factor.isNaN()) return
        val before = zoom
        zoom = (zoom + ln(factor.toDouble()) / ln(2.0)).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val real = 2.0.pow(zoom - before)
        val ox = fx - widthPx / 2f
        val oy = fy - heightPx / 2f
        // Mover el mapa como si el dedo hubiera ido del foco escalado al foco.
        panByPixels((-ox * (real - 1)).toFloat(), (-oy * (real - 1)).toFloat())
    }

    companion object {
        const val MIN_ZOOM = 3.0
        const val MAX_ZOOM = 19.5
    }
}
