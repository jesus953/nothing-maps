package com.nothingmaps.map.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView

/**
 * El motor propio dentro de una jerarquía de vistas normal (la `Presentation` del coche, que ya compone el mapa de
 * MapLibre, el velocímetro y las tarjetas): un `TextureView` que le presta su superficie a un [MapEngine].
 * No recibe gestos: en el coche llegan por el `SurfaceCallback`. [density] = píxeles por dp de esa pantalla.
 */
@SuppressLint("ViewConstructor")
class EngineTextureView(context: Context, val engine: MapEngine, private val density: Float) :
    TextureView(context), TextureView.SurfaceTextureListener {

    private var surface: Surface? = null

    init {
        isOpaque = true
        engine.maxFps = 60
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val s = Surface(texture)
        surface = s
        engine.setSurface(s, width, height, density)
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        surface?.let { engine.setSurface(it, width, height, density) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        engine.clearSurface()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
