package com.nothingmaps.map.engine

import android.opengl.GLES30

/**
 * Lo que va en 2D encima del mapa en la skin Minimapa, con las medidas del prototipo (`template.html`, en píxeles
 * lógicos de una pantalla de 1280 de ancho; aquí se multiplican por [scale]): el marco del panel (fondo exterior,
 * esquinas redondeadas y cerco), la flecha del jugador, el waypoint, la «N» y los puntos. Todo con distancias con
 * signo en el shader, así los bordes salen suaves a cualquier tamaño. Solo hilo GL.
 */
internal class HudLayer {
    private var program = 0
    private var vao = 0
    private var uRect = 0
    private var uView = 0
    private var uKind = 0
    private var uFill = 0
    private var uRing = 0
    private var uParams = 0
    private var uRot = 0
    private var uColorB = 0

    private var widthPx = 1f
    private var heightPx = 1f

    /** Píxeles reales por píxel lógico del prototipo. */
    var scale = 1f
        private set

    /** Píxeles reales por píxel lógico del prototipo para una superficie de [width] píxeles de ancho. */
    fun scaleFor(width: Int): Float = width / PROTO_WIDTH

    /** Panel del mapa (izquierda, arriba, derecha, abajo) en píxeles de la superficie. */
    val panel = FloatArray(4)

    fun begin(width: Int, height: Int) {
        widthPx = width.toFloat()
        heightPx = height.toFloat()
        scale = width / PROTO_WIDTH
        val m = PANEL_MARGIN * scale
        panel[0] = m; panel[1] = m; panel[2] = widthPx - m; panel[3] = heightPx - m
        if (program == 0) {
            program = GlUtil.program(VS, FS)
            uRect = GLES30.glGetUniformLocation(program, "uRect")
            uView = GLES30.glGetUniformLocation(program, "uView")
            uKind = GLES30.glGetUniformLocation(program, "uKind")
            uFill = GLES30.glGetUniformLocation(program, "uFill")
            uRing = GLES30.glGetUniformLocation(program, "uRing")
            uParams = GLES30.glGetUniformLocation(program, "uParams")
            uRot = GLES30.glGetUniformLocation(program, "uRot")
            uColorB = GLES30.glGetUniformLocation(program, "uColorB")
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0)
            vao = ids[0]
        }
        GLES30.glUseProgram(program)
        GLES30.glBindVertexArray(vao)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        // El shader devuelve color premultiplicado.
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUniform2f(uView, widthPx, heightPx)
    }

    private var texProgram = 0
    private var uTexRect = 0
    private var uTexView = 0
    private var uTexUv = 0
    private var uTexAlpha = 0
    private var iconTex = 0
    private var logoTex = 0

    private fun texture(bitmap: android.graphics.Bitmap): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        android.opengl.GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bitmap.recycle()
        return ids[0]
    }

    /** Pasa a pintar texturas (iconos y logo). Llamar una vez tras [begin] y antes de [icon] / [logo]. */
    fun beginTextures(userLogoPath: String?) {
        if (texProgram == 0) {
            texProgram = GlUtil.program(TEX_VS, TEX_FS)
            uTexRect = GLES30.glGetUniformLocation(texProgram, "uRect")
            uTexView = GLES30.glGetUniformLocation(texProgram, "uView")
            uTexUv = GLES30.glGetUniformLocation(texProgram, "uUv")
            uTexAlpha = GLES30.glGetUniformLocation(texProgram, "uAlpha")
            // A 3 píxeles por píxel lógico: nítido hasta en pantallas de coche de 1920 de ancho.
            iconTex = texture(IconAtlas.icons(3f))
            val user = userLogoPath?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it) }.getOrNull() }
            logoTex = texture(IconAtlas.logo(3f, user))
            user?.recycle()
        }
        GLES30.glUseProgram(texProgram)
        GLES30.glUniform2f(uTexView, widthPx, heightPx)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    /** Icono de un sitio centrado en ([cx], [cy]). */
    fun icon(cx: Float, cy: Float, icon: PoiIcon, alpha: Float = 1f) {
        val i = icon.ordinal
        val half = IconAtlas.CELL / 2f * scale
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, iconTex)
        GLES30.glUniform4f(uTexRect, cx, cy, half, half)
        GLES30.glUniform4f(
            uTexUv, (i % IconAtlas.COLUMNS).toFloat() / IconAtlas.COLUMNS, (i / IconAtlas.COLUMNS).toFloat() / IconAtlas.ROWS,
            1f / IconAtlas.COLUMNS, 1f / IconAtlas.ROWS,
        )
        GLES30.glUniform1f(uTexAlpha, alpha)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /**
     * Icono al parar, centrado en ([x], [y]) píxeles lógicos desde la esquina superior izquierda del panel:
     * [shown] 0..1 es la transición de 0,45 s del prototipo (aparece subiendo y creciendo del 96 % al 100 %).
     */
    fun logo(shown: Float, x: Float, y: Float) {
        if (shown <= 0.003f) return
        val k = 0.96f + 0.04f * shown
        val hw = IconAtlas.LOGO_W / 2f * scale * k
        val hh = IconAtlas.LOGO_H / 2f * scale * k
        val cx = panel[0] + x * scale
        val cy = panel[1] + y * scale + 8f * scale * (1f - shown)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, logoTex)
        GLES30.glUniform4f(uTexRect, cx, cy, hw, hh)
        GLES30.glUniform4f(uTexUv, 0f, 0f, 1f, 1f)
        GLES30.glUniform1f(uTexAlpha, shown)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** Vuelve a las formas (círculos) tras pintar texturas. */
    fun beginShapes() {
        GLES30.glUseProgram(program)
    }

    fun end() {
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun quad(cx: Float, cy: Float, halfW: Float, halfH: Float) {
        GLES30.glUniform4f(uRect, cx, cy, halfW, halfH)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /**
     * Marco del panel: por fuera, el fondo (degradado radial de [bgB] arriba a [bgA]); encima del mapa, un velo del
     * 5 % de ese fondo (el lienzo del prototipo va al 95 %), el cerco blanco de 2 px al 28 % y la sombra interior.
     */
    fun frame(bgA: FloatArray, bgB: FloatArray, gloss: Float) {
        GLES30.glUniform1i(uKind, KIND_FRAME)
        GLES30.glUniform4f(uFill, bgA[0], bgA[1], bgA[2], 1f)
        GLES30.glUniform4f(uColorB, bgB[0], bgB[1], bgB[2], 1f)
        GLES30.glUniform4f(uRing, panel[0], panel[1], panel[2], panel[3])
        GLES30.glUniform4f(uParams, PANEL_RADIUS * scale, 2f * scale, 50f * scale, gloss)
        quad(widthPx / 2f, heightPx / 2f, widthPx / 2f, heightPx / 2f)
    }

    /** Círculo con cerco y sombra: [kind] decide qué lleva dentro (nada, la flecha o la N). */
    private fun disc(kind: Int, cx: Float, cy: Float, diameter: Float, ring: Float, fill: FloatArray, ringAlpha: Float, rot: Float, shadowY: Float, shadowBlur: Float, shadowAlpha: Float) {
        val r = diameter / 2f * scale
        val ringPx = ring * scale
        val pad = r + ringPx + (shadowBlur + shadowY) * scale + 2f
        GLES30.glUniform1i(uKind, kind)
        GLES30.glUniform4f(uFill, fill[0], fill[1], fill[2], 1f)
        GLES30.glUniform4f(uRing, 1f, 1f, 1f, ringAlpha)
        GLES30.glUniform4f(uParams, r, ringPx, shadowY * scale, shadowBlur * scale)
        GLES30.glUniform4f(uColorB, 0f, 0f, 0f, shadowAlpha)
        GLES30.glUniform1f(uRot, rot)
        quad(cx, cy, pad, pad)
    }

    /**
     * Flecha del jugador: círculo negro con cerco blanco; la flecha gira [rotRad] dentro. El prototipo la hace de 40
     * con cerco de 3; se pidió más pequeña (30) y luego algo más grande (24-nov) → 38 con cerco de 3.
     */
    fun player(cx: Float, cy: Float, rotRad: Float) = disc(KIND_ARROW, cx, cy, 38f, 3f, BLACK, 0.9f, rotRad, 3f, 9f, 0.5f)

    /** Waypoint: círculo de 26 del color de la ruta con cerco blanco de 3. */
    fun waypoint(cx: Float, cy: Float, color: FloatArray) = disc(KIND_DISC, cx, cy, 26f, 3f, color, 1f, 0f, 2f, 8f, 0.4f)

    /** Brújula: círculo negro de 28 con cerco de 2 y una N blanca. */
    fun north(cx: Float, cy: Float) = disc(KIND_NORTH, cx, cy, 28f, 2f, BLACK, 0.9f, 0f, 0f, 0f, 0f)

    /** Punto blanco de 12 para lugares secundarios. */
    fun dot(cx: Float, cy: Float) = disc(KIND_DISC, cx, cy, 12f, 0f, WHITE, 0f, 0f, 1f, 4f, 0.4f)

    /**
     * Lleva un punto al borde del panel si queda fuera (o detrás de la cámara): sobre el rayo que va de la flecha
     * ([meX], [meY]) hacia él, hasta [margin] píxeles lógicos del borde. Igual que `clampEdge` del prototipo.
     * Deja el resultado en [out] y devuelve true si lo ha tenido que anclar.
     */
    fun clampToEdge(x: Float, y: Float, behind: Boolean, meX: Float, meY: Float, margin: Float, out: FloatArray): Boolean {
        val l = panel[0] + margin * scale
        val t = panel[1] + margin * scale
        val r = panel[2] - margin * scale
        val b = panel[3] - margin * scale
        var px = x
        var py = y
        if (behind) {
            px = panel[0] + panel[2] - x
            py = panel[3] + 60f * scale
        }
        if (px >= l && px <= r && py >= t && py <= b) {
            out[0] = px; out[1] = py
            return false
        }
        val dx = px - meX
        val dy = py - meY
        val tx = if (dx > 0f) (r - meX) / dx else if (dx < 0f) (l - meX) / dx else Float.MAX_VALUE
        val ty = if (dy > 0f) (b - meY) / dy else if (dy < 0f) (t - meY) / dy else Float.MAX_VALUE
        val k = minOf(kotlin.math.abs(tx), kotlin.math.abs(ty))
        out[0] = meX + dx * k
        out[1] = meY + dy * k
        return true
    }

    private companion object {
        /** Ancho del contenido del prototipo: 1280 menos los 84 de la barra lateral de Android Auto. */
        const val PROTO_WIDTH = 1196f
        const val PANEL_MARGIN = 10f
        const val PANEL_RADIUS = 26f

        const val KIND_FRAME = 0
        const val KIND_DISC = 1
        const val KIND_ARROW = 2
        const val KIND_NORTH = 3

        val BLACK = floatArrayOf(0x0D / 255f, 0x0D / 255f, 0x0F / 255f)
        val WHITE = floatArrayOf(1f, 1f, 1f)

        // Los mapas de bits de Android ya vienen con el color premultiplicado.
        const val TEX_VS = """#version 300 es
uniform vec4 uRect;
uniform vec2 uView;
uniform vec4 uUv;
out vec2 vUv;
void main() {
    vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vec2 p = uRect.xy + (c * 2.0 - 1.0) * uRect.zw;
    vUv = uUv.xy + c * uUv.zw;
    gl_Position = vec4(p.x / uView.x * 2.0 - 1.0, 1.0 - p.y / uView.y * 2.0, 0.0, 1.0);
}
"""
        const val TEX_FS = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
uniform float uAlpha;
in vec2 vUv;
out vec4 oColor;
void main() { oColor = texture(uTex, vUv) * uAlpha; }
"""

        const val VS = """#version 300 es
uniform vec4 uRect;
uniform vec2 uView;
out vec2 vPx;
void main() {
    vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vPx = uRect.xy + c * uRect.zw;
    gl_Position = vec4(vPx.x / uView.x * 2.0 - 1.0, 1.0 - vPx.y / uView.y * 2.0, 0.0, 1.0);
}
"""
        const val FS = """#version 300 es
precision highp float;
uniform vec4 uRect;
uniform vec2 uView;
uniform int uKind;
uniform vec4 uFill;
uniform vec4 uRing;
uniform vec4 uParams;
uniform vec4 uColorB;
uniform float uRot;
in vec2 vPx;
out vec4 oColor;

float sdRoundBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
float sdSeg(vec2 p, vec2 a, vec2 b) {
    vec2 pa = p - a, ba = b - a;
    return length(pa - ba * clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0));
}
float sdTri(vec2 p, vec2 p0, vec2 p1, vec2 p2) {
    vec2 e0 = p1 - p0, e1 = p2 - p1, e2 = p0 - p2;
    vec2 v0 = p - p0, v1 = p - p1, v2 = p - p2;
    vec2 pq0 = v0 - e0 * clamp(dot(v0, e0) / dot(e0, e0), 0.0, 1.0);
    vec2 pq1 = v1 - e1 * clamp(dot(v1, e1) / dot(e1, e1), 0.0, 1.0);
    vec2 pq2 = v2 - e2 * clamp(dot(v2, e2) / dot(e2, e2), 0.0, 1.0);
    float s = sign(e0.x * e2.y - e0.y * e2.x);
    vec2 d = min(min(vec2(dot(pq0, pq0), s * (v0.x * e0.y - v0.y * e0.x)),
                     vec2(dot(pq1, pq1), s * (v1.x * e1.y - v1.y * e1.x))),
                     vec2(dot(pq2, pq2), s * (v2.x * e2.y - v2.y * e2.x)));
    return -sqrt(d.x) * sign(d.y);
}
vec4 over(vec4 dst, vec3 rgb, float a) { return vec4(mix(dst.rgb, rgb, a), dst.a + a * (1.0 - dst.a)); }

void main() {
    if (uKind == 0) {
        // Marco: uRing = rectángulo del panel, uParams = (radio, cerco, sombra interior).
        vec2 c = (uRing.xy + uRing.zw) * 0.5;
        vec2 h = (uRing.zw - uRing.xy) * 0.5;
        float d = sdRoundBox(vPx - c, h, uParams.x);
        // Fondo exterior: degradado radial de 120 % × 90 % centrado arriba.
        vec2 g = (vPx - vec2(uView.x * 0.5, 0.0)) / (uView * vec2(1.2, 0.9));
        vec3 bg = mix(uColorB.rgb, uFill.rgb, clamp(length(g) / 0.75, 0.0, 1.0));
        float outside = smoothstep(-0.7, 0.7, d);
        vec4 col = vec4(bg * 0.05, 0.05);
        // Cristal: un brillo blanco que cae desde arriba, un reflejo diagonal muy tenue y un tinte frío abajo.
        vec2 uv = (vPx - uRing.xy) / (uRing.zw - uRing.xy);
        float gls = uParams.w;
        float sheen = pow(1.0 - clamp(uv.y / 0.42, 0.0, 1.0), 2.0) * 0.20;
        float streak = smoothstep(0.0, 0.5, 1.0 - abs((uv.x + uv.y * 0.55) - 0.62) * 3.2) * 0.06 * (1.0 - uv.y);
        col = over(col, vec3(1.0), (sheen + streak) * gls);
        col = over(col, vec3(0.45, 0.75, 1.0), smoothstep(0.55, 1.0, uv.y) * 0.10 * gls);
        float rim = (1.0 - smoothstep(uParams.y - 0.7, uParams.y + 0.7, -d)) * (1.0 - outside);
        float inner = clamp(1.0 + d / uParams.z, 0.0, 1.0);
        col = over(col, vec3(0.0), inner * inner * 0.14 * (1.0 - outside));
        col = over(col, vec3(1.0), rim * 0.28);
        col = mix(col, vec4(bg, 1.0), outside);
        oColor = col;
        return;
    }
    vec2 p = vPx - uRect.xy;
    float r = uParams.x;
    float d = length(p) - r;
    vec4 col = vec4(0.0);
    // Sombra: el mismo círculo, desplazado hacia abajo y difuminado.
    if (uColorB.a > 0.0) {
        float ds = length(p - vec2(0.0, uParams.z)) - (r + uParams.y);
        col = vec4(0.0, 0.0, 0.0, uColorB.a * (1.0 - smoothstep(-uParams.w * 0.3, uParams.w, ds)));
    }
    float ring = 1.0 - smoothstep(-0.6, 0.6, d - uParams.y);
    col = over(col, uRing.rgb, ring * uRing.a);
    float body = 1.0 - smoothstep(-0.6, 0.6, d);
    col = over(col, uFill.rgb, body);
    if (uKind == 2) {
        // Flecha «M12 3.5 19 20l-7-3.6L5 20z» al 56 % del círculo, girada.
        float k = r * 2.0 * 0.56 / 24.0;
        float cs = cos(-uRot), sn = sin(-uRot);
        vec2 q = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs) / k;
        float a = min(sdTri(q, vec2(0.0, -8.5), vec2(7.0, 8.0), vec2(0.0, 4.4)),
                      sdTri(q, vec2(0.0, -8.5), vec2(0.0, 4.4), vec2(-7.0, 8.0)));
        col = over(col, vec3(1.0), 1.0 - smoothstep(-0.6, 0.6, a * k));
    } else if (uKind == 3) {
        // «N» en negrita de 15 px sobre un círculo de 28.
        float k = r / 14.0;
        vec2 q = p / k;
        float a = min(min(sdSeg(q, vec2(-3.4, 5.0), vec2(-3.4, -5.0)), sdSeg(q, vec2(-3.4, -5.0), vec2(3.4, 5.0))),
                      sdSeg(q, vec2(3.4, 5.0), vec2(3.4, -5.0))) - 1.15;
        col = over(col, vec3(1.0), 1.0 - smoothstep(-0.6, 0.6, a * k));
    }
    oColor = col;
}
"""
    }
}
