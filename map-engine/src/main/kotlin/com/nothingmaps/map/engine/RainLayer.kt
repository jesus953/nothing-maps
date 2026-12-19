package com.nothingmaps.map.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.random.Random

/**
 * Lluvia del prototipo (`updRain` de minimapa/app.js): hasta 1.400 trazos que caen a 90 m/s en una caja de 200 × 200 m
 * alrededor del punto que mira la cámara, de 0 a 75 m de alto; cada trazo mide 5 m y va un poco inclinado.
 * Las gotas viven en metros respecto al centro de la cámara: cuando la cámara avanza se les resta lo que se ha
 * movido, así se quedan quietas sobre el mundo. Solo hilo GL.
 */
internal class RainLayer {
    private val drop = FloatArray(MAX * 3) // este, norte, alto
    private val data: FloatBuffer = ByteBuffer.allocateDirect(MAX * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var program = 0
    private var uMvp = 0
    private var uColor = 0
    private var vao = 0
    private var vbo = 0
    private var lastX = Double.NaN
    private var lastY = 0.0
    private val rnd = Random(7)

    init {
        for (k in 0 until MAX) {
            drop[k * 3] = (rnd.nextFloat() - 0.5f) * 200f
            drop[k * 3 + 1] = (rnd.nextFloat() - 0.5f) * 200f
            drop[k * 3 + 2] = rnd.nextFloat() * 70f
        }
    }

    /** [amount] 0..1 = cuánta lluvia (la fracción de trazos que se pintan). */
    fun draw(camera: MapCamera, amount: Float, dt: Float) {
        val n = (MAX * amount.coerceIn(0f, 1f)).toInt()
        if (n <= 0) {
            lastX = Double.NaN
            return
        }
        if (program == 0) {
            program = GlUtil.program(VS, FS)
            uMvp = GLES30.glGetUniformLocation(program, "uMvp")
            uColor = GLES30.glGetUniformLocation(program, "uColor")
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0); vao = ids[0]
            GLES30.glGenBuffers(1, ids, 0); vbo = ids[0]
            GLES30.glBindVertexArray(vao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, MAX * 6 * 4, null, GLES30.GL_DYNAMIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, 0)
            GLES30.glBindVertexArray(0)
        }
        // Lo que se ha movido la cámara desde el fotograma anterior, en metros.
        var shiftE = 0f
        var shiftN = 0f
        if (!lastX.isNaN()) {
            val mpu = camera.metersPerUnit
            shiftE = ((camera.centerX - lastX) * mpu).toFloat()
            shiftN = (-(camera.centerY - lastY) * mpu).toFloat()
            if (kotlin.math.abs(shiftE) > 150f || kotlin.math.abs(shiftN) > 150f) { shiftE = 0f; shiftN = 0f } // salto de cámara
        }
        lastX = camera.centerX
        lastY = camera.centerY
        data.position(0)
        for (k in 0 until n) {
            var x = drop[k * 3] - shiftE
            var y = drop[k * 3 + 1] - shiftN
            var z = drop[k * 3 + 2] - dt * 90f
            if (z < 0f || kotlin.math.abs(x) > 100f || kotlin.math.abs(y) > 100f) {
                x = (rnd.nextFloat() - 0.5f) * 200f
                y = (rnd.nextFloat() - 0.5f) * 200f
                z = 50f + rnd.nextFloat() * 25f
            }
            drop[k * 3] = x; drop[k * 3 + 1] = y; drop[k * 3 + 2] = z
            data.put(x).put(y).put(z).put(x + 0.6f).put(y).put(z + 5f)
        }
        data.position(0)
        GLES30.glUseProgram(program)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, camera.viewProj, 0)
        GLES30.glUniform4f(uColor, 0xD8 / 255f, 0xE2 / 255f, 1f, 0.35f)
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, n * 6 * 4, data)
        GLES30.glLineWidth((1.4f * camera.density).coerceAtLeast(1f))
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, n * 2)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private companion object {
        const val MAX = 1400
        const val VS = """#version 300 es
uniform mat4 uMvp;
layout(location = 0) in vec3 aPos;
void main() { gl_Position = uMvp * vec4(aPos, 1.0); }
"""
        const val FS = """#version 300 es
precision mediump float;
uniform vec4 uColor;
out vec4 oColor;
void main() { oColor = uColor; }
"""
    }
}
