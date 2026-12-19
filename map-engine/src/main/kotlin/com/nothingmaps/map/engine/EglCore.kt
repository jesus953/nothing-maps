package com.nothingmaps.map.engine

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.view.Surface

/** Contexto EGL propio con OpenGL ES 3.0 y una superficie de ventana intercambiable. Solo desde el hilo GL. */
internal class EglCore {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

    /** Muestras de MSAA conseguidas (4 o 0). */
    var samples = 0
        private set

    val hasSurface: Boolean get() = surface != EGL14.EGL_NO_SURFACE

    fun init() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "sin pantalla EGL" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize falló" }
        config = chooseConfig(4)?.also { samples = 4 } ?: chooseConfig(0) ?: error("sin configuración EGL para ES 3.0")
        val attrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, attrs, 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "no se pudo crear el contexto ES 3.0 (0x${Integer.toHexString(EGL14.eglGetError())})" }
    }

    private fun chooseConfig(msaa: Int): EGLConfig? {
        val attrs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 24,
            EGL14.EGL_STENCIL_SIZE, 8,
            EGL14.EGL_SAMPLE_BUFFERS, if (msaa > 0) 1 else 0,
            EGL14.EGL_SAMPLES, msaa,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, num, 0) || num[0] < 1) return null
        return configs[0]
    }

    /** Sustituye la superficie de ventana. Devuelve false si [window] ya no vale. */
    fun setSurface(window: Surface?): Boolean {
        releaseSurface()
        if (window == null || !window.isValid) return false
        val s = try {
            EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        } catch (e: RuntimeException) {
            EGL14.EGL_NO_SURFACE
        }
        if (s == null || s == EGL14.EGL_NO_SURFACE) return false
        surface = s
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            releaseSurface()
            return false
        }
        EGL14.eglSwapInterval(display, 1)
        return true
    }

    fun releaseSurface() {
        if (surface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            surface = EGL14.EGL_NO_SURFACE
        }
    }

    /** false = la superficie se ha perdido y hay que esperar a una nueva. */
    fun swap(): Boolean = surface != EGL14.EGL_NO_SURFACE && EGL14.eglSwapBuffers(display, surface)

    fun release() {
        releaseSurface()
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        if (display != EGL14.EGL_NO_DISPLAY) EGL14.eglTerminate(display)
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    private companion object {
        const val EGL_OPENGL_ES3_BIT = 0x40
    }
}
