package com.nothingmaps.map.engine

import android.opengl.GLES30

/**
 * El mapa se pinta primero aquí, fuera de pantalla, y luego se lleva a la superficie con un desenfoque suave: es lo
 * que le da al minimapa de referencia su aspecto de cristal esmerilado (bordes blandos, nada recortado en seco).
 * El desenfoque crece hacia arriba de la pantalla, o sea, con la distancia. Solo hilo GL.
 */
internal class SceneBuffer {
    private var fbo = 0
    private var tex = 0
    private var depth = 0
    private var msFbo = 0
    private var msColor = 0
    var width = 0
        private set
    var height = 0
        private set

    private var program = 0
    private var uTexel = 0
    private var uBlur = 0
    private var vao = 0

    /** Prepara (o redimensiona) el búfer y deja activo su framebuffer con su viewport. */
    fun begin(w: Int, h: Int) {
        if (w != width || h != height || fbo == 0) {
            release()
            width = w
            height = h
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0); tex = ids[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            // Se pinta en un framebuffer con 4 muestras por píxel (bordes limpios, sin dientes de sierra) y luego se
            // resuelve a la textura que lee el desenfoque.
            GLES30.glGenFramebuffers(1, ids, 0); fbo = ids[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "framebuffer incompleto" }
            GLES30.glGenRenderbuffers(1, ids, 0); msColor = ids[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, msColor)
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, SAMPLES, GLES30.GL_RGBA8, w, h)
            GLES30.glGenRenderbuffers(1, ids, 0); depth = ids[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depth)
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, SAMPLES, GLES30.GL_DEPTH24_STENCIL8, w, h)
            GLES30.glGenFramebuffers(1, ids, 0); msFbo = ids[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, msFbo)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, msColor)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_STENCIL_ATTACHMENT, GLES30.GL_RENDERBUFFER, depth)
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "framebuffer multimuestra incompleto" }
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, msFbo)
        GLES30.glViewport(0, 0, width, height)
    }

    /** Vuelve a la superficie ([outW] × [outH]) y pinta en ella el mapa desenfocado; [blur] = radio base en texels. */
    fun present(outW: Int, outH: Int, blur: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, msFbo)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, fbo)
        GLES30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, outW, outH)
        if (program == 0) {
            program = GlUtil.program(VS, FS)
            uTexel = GLES30.glGetUniformLocation(program, "uTexel")
            uBlur = GLES30.glGetUniformLocation(program, "uBlur")
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0)
            vao = ids[0]
        }
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_STENCIL_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glUniform2f(uTexel, 1f / width, 1f / height)
        GLES30.glUniform1f(uBlur, blur)
        GLES30.glBindVertexArray(vao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
    }

    private fun release() {
        if (fbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
        if (tex != 0) GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        if (depth != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(depth), 0)
        if (msColor != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(msColor), 0)
        if (msFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(msFbo), 0)
        fbo = 0; tex = 0; depth = 0; msColor = 0; msFbo = 0
    }

    private companion object {
        const val SAMPLES = 4

        const val VS = """#version 300 es
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""
        // Doce muestras en espiral (ángulo áureo) más la central. El radio crece hacia arriba (lo lejano).
        const val FS = """#version 300 es
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uTexel;
uniform float uBlur;
in vec2 vUv;
out vec4 oColor;
void main() {
    float r = uBlur * mix(0.8, 1.7, smoothstep(0.35, 1.0, vUv.y));
    vec3 sum = texture(uTex, vUv).rgb * 1.5;
    float w = 1.5;
    for (int i = 1; i <= 12; i++) {
        float a = float(i) * 2.39996;
        float d = sqrt(float(i) / 12.0) * r;
        sum += texture(uTex, vUv + vec2(cos(a), sin(a)) * d * uTexel).rgb;
        w += 1.0;
    }
    oColor = vec4(sum / w, 1.0);
}
"""
    }
}
