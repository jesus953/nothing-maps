package com.nothingmaps.map.engine

import android.opengl.GLES30
import android.opengl.Matrix
import com.nothingmaps.map.data.Mercator
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Una ruta que pintar: [latLon] = [lat0, lon0, lat1, lon1, …]; [primary] = la elegida (las demás van atenuadas). */
class RouteSpec(val latLon: DoubleArray, val primary: Boolean)

/**
 * La ruta de la skin (brief §4.3): exactamente la polilínea del router, pintada ENCIMA de las calles que ya hay
 * (nunca crea calzada ni borra nada), como tres cintas con el mismo trazado: glow, núcleo y brillo central.
 * Cada vértice lleva su distancia acumulada, así el desvanecido delante de la flecha y al fondo se hace en la GPU
 * con un uniforme y no hay que regenerar geometría en cada fotograma. Solo hilo GL.
 */
internal class RouteLayer {
    private class Route(val spec: RouteSpec) {
        var originX = 0.0
        var originY = 0.0
        var mpuOrigin = 1.0
        /** Trazado en metros respecto al origen (X este, Y norte) y distancia acumulada de cada punto. */
        var xy = FloatArray(0)
        var s = FloatArray(0)
        var vbo = 0
        var vao = 0
        var vertexCount = 0
        var uploaded = false
        var hint = 0
        /** Distancia acumulada de cada giro (cambio de rumbo de más de 40° en unos 24 m). */
        var turns = FloatArray(0)
    }

    private var routes: List<Route> = emptyList()
    private val stale = ArrayList<Route>()
    private var program = 0
    private var uMvp = 0
    private var uHalf = 0
    private var uColor = 0
    private var uCar = 0
    private var uFar = 0
    private var uZ = 0
    private var uSoft = 0
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)

    /** Color vigente (se acerca al de la variante elegida en ~0,3 s). */
    private val color = floatArrayOf(1f, 0.373f, 0.682f)
    private val target = floatArrayOf(1f, 0.373f, 0.682f)

    val currentColor: FloatArray get() = color

    fun setVariantColor(rgb: Int, immediate: Boolean) {
        target[0] = ((rgb shr 16) and 0xFF) / 255f
        target[1] = ((rgb shr 8) and 0xFF) / 255f
        target[2] = (rgb and 0xFF) / 255f
        if (immediate) target.copyInto(color)
    }

    /** true mientras el color siga cambiando (hay que pintar otro fotograma). */
    fun stepColor(dt: Float): Boolean {
        var moving = false
        val k = 1f - kotlin.math.exp(-dt * 10f) // ~0,3 s
        for (i in 0..2) {
            val d = target[i] - color[i]
            if (kotlin.math.abs(d) > 0.004f) {
                color[i] += d * k
                moving = true
            } else {
                color[i] = target[i]
            }
        }
        return moving
    }

    fun setRoutes(specs: List<RouteSpec>) {
        stale.addAll(routes)
        routes = specs.filter { it.latLon.size >= 4 }.map { build(it) }
    }

    val hasRoutes: Boolean get() = routes.isNotEmpty()

    private fun build(spec: RouteSpec): Route {
        val r = Route(spec)
        val n = spec.latLon.size / 2
        r.originX = Mercator.xOfLon(spec.latLon[1])
        r.originY = Mercator.yOfLat(spec.latLon[0])
        r.mpuOrigin = Mercator.metersPerUnit(r.originY)
        val xy = FloatArray(n * 2)
        val s = FloatArray(n)
        var m = 0
        var acc = 0.0
        for (i in 0 until n) {
            val x = ((Mercator.xOfLon(spec.latLon[i * 2 + 1]) - r.originX) * r.mpuOrigin).toFloat()
            val y = (-(Mercator.yOfLat(spec.latLon[i * 2]) - r.originY) * r.mpuOrigin).toFloat()
            if (m > 0) {
                val dx = x - xy[(m - 1) * 2]
                val dy = y - xy[(m - 1) * 2 + 1]
                val len = sqrt(dx * dx + dy * dy)
                if (len < 0.05f) continue // puntos repetidos
                acc += len
            }
            xy[m * 2] = x
            xy[m * 2 + 1] = y
            s[m] = acc.toFloat()
            m++
        }
        // Giros curvos, como en el prototipo: cada esquina se recorta y se une con una curva de Bézier.
        val smooth = roundTurns(xy.copyOf(m * 2), TURN_RADIUS_M)
        val k = smooth.size / 2
        val ss = FloatArray(k)
        for (i in 1 until k) {
            val dx = smooth[i * 2] - smooth[i * 2 - 2]
            val dy = smooth[i * 2 + 1] - smooth[i * 2 - 1]
            ss[i] = ss[i - 1] + sqrt(dx * dx + dy * dy)
        }
        r.xy = smooth
        r.s = ss
        r.turns = findTurns(r.xy, r.s)
        return r
    }

    /**
     * Redondea los vértices de una polilínea abierta: en cada giro de más de ~8° se recorta hasta [radius] metros
     * a cada lado (como mucho, el 45 % del tramo) y se sustituye el pico por una Bézier cuadrática. La curva queda
     * por dentro del giro, así que la ruta no se sale de la calzada.
     */
    private fun roundTurns(xy: FloatArray, radius: Float): FloatArray {
        val n = xy.size / 2
        if (n < 3) return xy
        val out = ArrayList<Float>(n * 4)
        out.add(xy[0]); out.add(xy[1])
        for (i in 1 until n - 1) {
            val px = xy[i * 2]
            val py = xy[i * 2 + 1]
            var ux = xy[i * 2 - 2] - px
            var uy = xy[i * 2 - 1] - py
            var vx = xy[i * 2 + 2] - px
            var vy = xy[i * 2 + 3] - py
            val lu = sqrt(ux * ux + uy * uy)
            val lv = sqrt(vx * vx + vy * vy)
            if (lu < 0.3f || lv < 0.3f) { out.add(px); out.add(py); continue }
            ux /= lu; uy /= lu; vx /= lv; vy /= lv
            val cosA = ux * vx + uy * vy
            if (cosA < -0.99f) { out.add(px); out.add(py); continue } // casi recto
            val d = min(radius, min(lu, lv) * 0.45f)
            val sx = px + ux * d
            val sy = py + uy * d
            val ex = px + vx * d
            val ey = py + vy * d
            val steps = if (cosA > -0.5f) 10 else 6
            for (q in 0..steps) {
                val t = q.toFloat() / steps
                val it = 1f - t
                out.add(it * it * sx + 2f * it * t * px + t * t * ex)
                out.add(it * it * sy + 2f * it * t * py + t * t * ey)
            }
        }
        out.add(xy[n * 2 - 2]); out.add(xy[n * 2 - 1])
        return out.toFloatArray()
    }

    private fun findTurns(xy: FloatArray, s: FloatArray): FloatArray {
        val n = s.size
        val out = ArrayList<Float>()
        var last = -1e9f
        for (i in 1 until n - 1) {
            // Rumbo unos 12 m antes y 12 m después del vértice.
            var a = i
            while (a > 0 && s[i] - s[a] < 12f) a--
            var b = i
            while (b < n - 1 && s[b] - s[i] < 12f) b++
            val h1 = kotlin.math.atan2(xy[i * 2] - xy[a * 2], xy[i * 2 + 1] - xy[a * 2 + 1])
            val h2 = kotlin.math.atan2(xy[b * 2] - xy[i * 2], xy[b * 2 + 1] - xy[i * 2 + 1])
            var d = kotlin.math.abs(h2 - h1)
            if (d > Math.PI) d = (2 * Math.PI - d).toFloat()
            if (d > 0.7f && s[i] - last > 30f) {
                out.add(s[i])
                last = s[i]
            }
        }
        return out.toFloatArray()
    }

    /** Metros hasta el siguiente giro de la ruta principal desde [carS]; null si no queda ninguno. */
    fun nextTurnAhead(carS: Float): Float? {
        val r = routes.firstOrNull { it.spec.primary } ?: return null
        for (t in r.turns) if (t > carS + 0.5f) return t - carS
        return null
    }

    /**
     * Distancia recorrida (metros desde el inicio de la ruta principal) del punto de la ruta más cercano a
     * ([mx], [my]) en mercator; null si no hay ruta principal o el punto queda a más de [maxOffM] metros.
     */
    fun progressOf(mx: Double, my: Double, maxOffM: Float): Float? {
        val r = routes.firstOrNull { it.spec.primary } ?: return null
        val n = r.s.size
        if (n < 2) return null
        val px = ((mx - r.originX) * r.mpuOrigin).toFloat()
        val py = (-(my - r.originY) * r.mpuOrigin).toFloat()
        var best = Float.MAX_VALUE
        var bestS = 0f
        var bestI = r.hint
        // Primero cerca de donde estaba (lo normal es avanzar); si no cuadra, toda la ruta.
        fun scan(from: Int, to: Int) {
            for (i in max(0, from) until min(n - 1, to)) {
                val ax = r.xy[i * 2]
                val ay = r.xy[i * 2 + 1]
                val dx = r.xy[i * 2 + 2] - ax
                val dy = r.xy[i * 2 + 3] - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 < 1e-6f) 0f else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
                val cx = ax + dx * t - px
                val cy = ay + dy * t - py
                val d = cx * cx + cy * cy
                if (d < best) {
                    best = d
                    bestS = r.s[i] + (r.s[i + 1] - r.s[i]) * t
                    bestI = i
                }
            }
        }
        scan(r.hint - 4, r.hint + 40)
        if (best > 25f * 25f) scan(0, n - 1)
        if (best > maxOffM * maxOffM) return null
        r.hint = bestI
        return bestS
    }

    private fun ensureProgram() {
        if (program != 0) return
        program = GlUtil.program(VS, FS)
        uMvp = GLES30.glGetUniformLocation(program, "uMvp")
        uHalf = GLES30.glGetUniformLocation(program, "uHalf")
        uColor = GLES30.glGetUniformLocation(program, "uColor")
        uCar = GLES30.glGetUniformLocation(program, "uCar")
        uFar = GLES30.glGetUniformLocation(program, "uFar")
        uZ = GLES30.glGetUniformLocation(program, "uZ")
        uSoft = GLES30.glGetUniformLocation(program, "uSoft")
    }

    private fun upload(r: Route) {
        val n = r.s.size
        // Dos vértices por punto (uno a cada lado), con la normal en inglete para que la cinta no se abra en los giros.
        val buf = ByteBuffer.allocateDirect(n * 2 * BYTES).order(ByteOrder.nativeOrder())
        for (i in 0 until n) {
            val x = r.xy[i * 2]
            val y = r.xy[i * 2 + 1]
            var nx = 0f
            var ny = 0f
            var px = 0f
            var py = 0f
            var hasPrev = false
            if (i > 0) {
                val dx = x - r.xy[i * 2 - 2]
                val dy = y - r.xy[i * 2 - 1]
                val len = sqrt(dx * dx + dy * dy)
                px = -dy / len; py = dx / len
                nx += px; ny += py
                hasPrev = true
            }
            var scale = 1f
            if (i < n - 1) {
                val dx = r.xy[i * 2 + 2] - x
                val dy = r.xy[i * 2 + 3] - y
                val len = sqrt(dx * dx + dy * dy)
                val qx = -dy / len
                val qy = dx / len
                nx += qx; ny += qy
                if (hasPrev) {
                    val l = sqrt(nx * nx + ny * ny)
                    if (l > 1e-4f) {
                        nx /= l; ny /= l
                        // Inglete: 1/cos del medio ángulo, con tope para los giros muy cerrados.
                        scale = min(2.2f, 1f / max(0.2f, nx * qx + ny * qy))
                    } else {
                        nx = qx; ny = qy
                    }
                }
            }
            nx *= scale; ny *= scale
            buf.putFloat(x).putFloat(y).putFloat(nx).putFloat(ny).putFloat(r.s[i]).putFloat(1f)
            buf.putFloat(x).putFloat(y).putFloat(-nx).putFloat(-ny).putFloat(r.s[i]).putFloat(-1f)
        }
        buf.position(0)
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0); r.vao = ids[0]
        GLES30.glGenBuffers(1, ids, 0); r.vbo = ids[0]
        GLES30.glBindVertexArray(r.vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, r.vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, buf.capacity(), buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, BYTES, 8)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, BYTES, 16)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, BYTES, 20)
        GLES30.glBindVertexArray(0)
        r.vertexCount = n * 2
        r.uploaded = true
    }

    private fun free(r: Route) {
        if (!r.uploaded) return
        GLES30.glDeleteVertexArrays(1, intArrayOf(r.vao), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(r.vbo), 0)
        r.uploaded = false
    }

    /**
     * [carS] = metros recorridos de la ruta principal (null = sin vehículo: se ve entera); [farM] = distancia a la que
     * se funde con la niebla; [glowAlpha] = opacidad del glow según la paleta.
     */
    fun draw(camera: MapCamera, carS: Float?, farM: Float, glowAlpha: Float) {
        for (r in stale) free(r)
        stale.clear()
        if (routes.isEmpty()) return
        ensureProgram()
        GLES30.glUseProgram(program)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val mpp = camera.metersPerPixel.toFloat()
        val dens = camera.density
        // Semianchos del prototipo (3,4 / 1,7 / 0,5 sobre una calle de semiancho 3,4) llevados a una calzada real
        // de 6 m: el glow ocupa la calzada, el núcleo la mitad. Con un mínimo en píxeles para verla de lejos.
        val glow = max(3.4f, 5.5f * dens * mpp)
        val core = max(1.9f, 2.6f * dens * mpp)
        // Cada cinta pinta cada píxel una sola vez (stencil): donde la ruta se pliega o pasa dos veces no se suman
        // las transparencias, que era lo que dejaba facetas y manchas más oscuras en los giros.
        GLES30.glEnable(GLES30.GL_STENCIL_TEST)
        GLES30.glStencilMask(0xFF)
        GLES30.glStencilOp(GLES30.GL_KEEP, GLES30.GL_KEEP, GLES30.GL_REPLACE)
        stencilRef = 200
        // Las alternativas primero (debajo) y la principal al final.
        for (r in routes.sortedBy { it.spec.primary }) {
            if (!r.uploaded) upload(r)
            val mpu = camera.metersPerUnit
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, ((r.originX - camera.centerX) * mpu).toFloat(), (-(r.originY - camera.centerY) * mpu).toFloat(), 0f)
            val k = (mpu / r.mpuOrigin).toFloat()
            Matrix.scaleM(model, 0, k, k, 1f)
            Matrix.multiplyMM(mvp, 0, camera.viewProj, 0, model, 0)
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
            GLES30.glBindVertexArray(r.vao)
            if (r.spec.primary) {
                GLES30.glUniform1f(uCar, carS ?: -1e9f)
                GLES30.glUniform1f(uFar, if (carS != null) farM else 1e9f)
                // Como el minimapa de referencia: una banda rosa PLANA (sin raya central) con el borde suave y un
                // halo tenue alrededor que solo se nota de noche.
                pass(r, glow, 0.20f, color[0], color[1], color[2], glowAlpha * 0.7f, soft = 0f)
                pass(r, core, 0.25f, color[0], color[1], color[2], 1f, soft = 0.78f)
            } else {
                GLES30.glUniform1f(uCar, -1e9f)
                GLES30.glUniform1f(uFar, 1e9f)
                pass(r, core * 0.85f, 0.15f, color[0], color[1], color[2], 0.38f, soft = 0.78f)
            }
        }
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private var stencilRef = 200

    /** [soft] = fracción del semiancho que va opaca; de ahí al borde se desvanece (0 = todo degradado). */
    private fun pass(r: Route, half: Float, z: Float, red: Float, green: Float, blue: Float, alpha: Float, soft: Float) {
        GLES30.glUniform1f(uSoft, soft)
        GLES30.glUniform1f(uHalf, half)
        GLES30.glUniform1f(uZ, z)
        GLES30.glUniform4f(uColor, red, green, blue, alpha)
        stencilRef = if (stencilRef >= 250) 200 else stencilRef + 1
        GLES30.glStencilFunc(GLES30.GL_NOTEQUAL, stencilRef, 0xFF)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, r.vertexCount)
    }

    private companion object {
        const val BYTES = 24

        /** Recorte de cada esquina de la ruta (el prototipo usa 9 en sus cruces). */
        const val TURN_RADIUS_M = 9f

        const val VS = """#version 300 es
uniform mat4 uMvp;
uniform float uHalf;
uniform float uZ;
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aNormal;
layout(location = 2) in float aS;
layout(location = 3) in float aSide;
out float vS;
out float vSide;
void main() {
    vS = aS;
    vSide = aSide;
    gl_Position = uMvp * vec4(aPos + aNormal * uHalf, uZ, 1.0);
}
"""
        // Nace transparente justo delante de la flecha y se funde con la niebla al fondo; lo recorrido no se pinta.
        const val FS = """#version 300 es
precision mediump float;
uniform vec4 uColor;
uniform float uCar;
uniform float uFar;
uniform float uSoft;
in float vS;
in float vSide;
out vec4 oColor;
void main() {
    float ahead = vS - uCar;
    float a = uCar < -1e8 ? 1.0 : smoothstep(1.0, 14.0, ahead) * (1.0 - smoothstep(uFar * 0.5, uFar, ahead));
    a *= 1.0 - smoothstep(uSoft, 1.0, abs(vSide));
    if (a < 0.004) discard;
    oColor = vec4(uColor.rgb, uColor.a * a);
}
"""
    }
}

internal object GlUtil {
    fun program(vsSrc: String, fsSrc: String): Int {
        fun shader(type: Int, src: String): Int {
            val sh = GLES30.glCreateShader(type)
            GLES30.glShaderSource(sh, src)
            GLES30.glCompileShader(sh)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(sh, GLES30.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: ${GLES30.glGetShaderInfoLog(sh)}" }
            return sh
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, vsSrc))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, fsSrc))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "programa: ${GLES30.glGetProgramInfoLog(p)}" }
        return p
    }
}
