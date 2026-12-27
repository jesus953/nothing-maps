package com.nothingmaps.core.map.surface

import android.content.Context
import android.view.View
import com.nothingmaps.core.map.MapMarkers
import com.nothingmaps.core.map.RouteDisplay

/**
 * Cámara del mapa de MapLibre de la superficie. [flat] = encuadre cenital (vista previa); [following] = el mapa
 * sigue al vehículo (nadie lo ha movido). ([offsetXPx], [offsetYPx]) = dónde cae el punto mirado respecto al centro
 * de la superficie según MapLibre (foco al 70 %, hueco junto a la tarjeta…); [areaOffsetYPx] = lo mismo en vertical
 * contando solo el área estable del coche (sin el foco).
 */
class SkinCamera(
    val lat: Double,
    val lon: Double,
    val zoom: Double,
    val bearing: Double,
    val flat: Boolean,
    val following: Boolean,
    val offsetXPx: Float,
    val offsetYPx: Float,
    val areaOffsetYPx: Float,
    /**
     * true = cuando no se sigue al vehículo, la skin calca el zoom del mapa de debajo (el móvil, donde los gestos
     * los recibe ese mapa y tienen que cuadrar 1:1); false = usa su propia distancia (el coche).
     */
    val mirror: Boolean = false,
)

/**
 * Una skin pintada por otro motor encima del mapa de MapLibre de la superficie del coche ([SurfaceMapHost.setSkinLayer]).
 * El anfitrión le da la cámara en cada fotograma y la escena cuando cambia; la capa solo pinta.
 */
interface SurfaceSkinLayer {
    /** Vista opaca que tapa el mapa de MapLibre. [density] = píxeles por dp de la pantalla del coche. */
    fun createView(context: Context, density: Float): View

    /** Cámara de MapLibre en este fotograma y cómo está colocada. */
    fun onCamera(camera: SkinCamera)

    /**
     * Metros de suelo que recorre el dedo por píxel en la cámara de la skin, en horizontal y en vertical (con la
     * cámara inclinada, un píxel hacia arriba son más metros), para una superficie de [heightPx] de alto. null = la
     * skin usa la misma escala que el mapa de debajo.
     */
    fun groundPerPixel(heightPx: Int): FloatArray? = null

    /** Rutas y marcadores que hay que pintar. */
    fun onScene(routes: List<RouteDisplay>, markers: MapMarkers) = Unit

    /**
     * true si el motor de la skin ha muerto y su vista ya no tapa el mapa: el anfitrión deja de frenar el mapa de
     * MapLibre (que vuelve a ser el que se ve).
     */
    val isDead: Boolean get() = false

    /** La capa ya no se usa: suelta el motor. */
    fun destroy()
}
