package com.nothingmaps.map.engine

import android.annotation.SuppressLint
import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView

/**
 * El motor propio en el móvil: un `SurfaceView` que le presta su superficie a un [MapEngine] y le reenvía los
 * gestos (arrastrar con inercia, pellizcar, doble toque para acercar, toque con dos dedos para alejar).
 * El motor lo crea y lo destruye quien use la vista.
 */
@SuppressLint("ViewConstructor")
class EngineMapView(context: Context, val engine: MapEngine) : SurfaceView(context), SurfaceHolder.Callback {

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                engine.scaleBy(d.scaleFactor, d.focusX, d.focusY)
                return true
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                engine.fling(0f, 0f)
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                // GestureDetector da el desplazamiento al revés (lo que «se ha ido» el contenido).
                if (!scaleDetector.isInProgress) engine.scrollBy(-dx, -dy)
                return true
            }

            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (!scaleDetector.isInProgress) engine.fling(vx, vy)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                engine.zoomAnimated(1.0, e.x, e.y)
                return true
            }
        },
    )

    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        engine.setSurface(holder.surface, width, height, resources.displayMetrics.density)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        engine.clearSurface()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }
}
