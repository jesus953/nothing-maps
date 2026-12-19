package com.nothingmaps.feature.auto.map

import com.nothingmaps.core.map.surface.SurfaceBanner
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.map.NavArrowMarker
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.model.LatLng
import kotlinx.coroutines.flow.StateFlow

/**
 * Contrato entre las pantallas del coche (ui-compose, navegacion) y el mapa de la superficie
 * (mapa; D-29). Lo escribe T9.0; T9.5 lo implementa de verdad en [CarMapController] sobre
 * [SurfaceCallback][androidx.car.app.SurfaceCallback] (plan-auto.md §2.3).
 *
 * Las pantallas solo dicen QUÉ se ve ([setScene]) y reenvían los botones de la tira de mapa ([onAction]; la tira
 * común la monta [CarMapActions]). Cámara, gestos, rutas y marcadores son cosa del mapa.
 */
interface CarMap {
    fun setScene(scene: CarMapScene)
    fun onAction(action: CarMapAction)

    /** false tras un pan/zoom del usuario: la tira muestra "Recentrar" (§2.4). */
    val following: StateFlow<Boolean>

    /**
     * Toque simple sobre una ruta de la vista previa (la línea o su burbuja, ±24 dp: la línea es fina): llega el
     * [RouteDisplay.id] tocado. Es la forma de elegir la alternativa tocándola en el mapa (requisito del cliente,
     * PROGRESO §2c); quien escucha cambia la selección y vuelve a llamar a [setScene] con los roles intercambiados.
     * Solo en [CarMapScene.Preview]; null deja de escuchar. Por defecto no hace nada (dobles de prueba).
     */
    fun setOnRouteClick(listener: ((routeId: String) -> Unit)?) = Unit

    /**
     * Presta la superficie del coche a otro (espejo de pantalla, T8.11): el mapa la suelta y [borrower] la recibe, con
     * los toques y arrastres del coche. null la devuelve y el mapa vuelve a pintarse. Por defecto no hace nada.
     */
    fun lendSurface(borrower: SurfaceBorrower?) = Unit
}

/** Quien pinta en la superficie del coche mientras el mapa se la presta ([CarMap.lendSurface]). */
interface SurfaceBorrower {
    /** Superficie nueva (o la misma con otro tamaño); null = ya no hay superficie (soltarla antes de volver). */
    fun onSurface(surface: android.view.Surface?, widthPx: Int, heightPx: Int, densityDpi: Int)
    fun onClick(x: Float, y: Float) {}
    fun onScroll(distanceX: Float, distanceY: Float) {}
}

sealed interface CarMapScene {
    /** Norte arriba z16, sigue al puck. */
    data class Explore(
        val puck: PuckMarker?,
        /** Tarjeta propia encima (Buscar); el puck se centra a su derecha. */
        val panel: SurfacePanel? = null,
    ) : CarMapScene

    /**
     * Encaja todas las rutas (y el destino) en el área visible, norte arriba. Cambiar solo los roles (elegir la otra
     * ruta) no vuelve a encuadrar. [puck]: la posición del usuario, si se quiere ver el origen como en el planificador.
     */
    data class Preview(
        val routes: List<RouteDisplay>,
        val destination: LatLng,
        val puck: PuckMarker? = null,
        /** Cuenta atrás de «Ir directo» (píldora con barra arriba del mapa). */
        val banner: SurfaceBanner? = null,
        /** Tarjeta propia arriba a la izquierda (la vista previa con nuestro estilo); las rutas se encajan a su derecha. */
        val panel: SurfacePanel? = null,
    ) : CarMapScene

    /**
     * NavCamera.followFor(route.mode, speedKmh) + zoom manual ±2 como NavigationViewModel; al entrar, la ruta entera y
     * de ahí a la flecha (sin pasar por el mundo). Boceto F10-C: [radars] (los de la ruta, `RadarFeed.cameras`) en el
     * mapa, y velocímetro + señal de límite ([speedLimitKmh]: el del radar o, si no, el de la vía) pintados en la
     * superficie, abajo a la izquierda del área estable; el velocímetro se pone rojo si [speedKmh] lo supera.
     */
    data class Navigation(
        val route: RouteDisplay,
        val arrow: NavArrowMarker?,
        val speedKmh: Int?,
        val speedLimitKmh: Int? = null,
        val radars: List<LatLng> = emptyList(),
        /** Aviso de radar propio con barra (sustituye a la alerta del sistema de Android Auto). */
        val banner: SurfaceBanner? = null,
        /** Tarjetas propias de maniobra y llegada (sustituyen a las de Android Auto); la flecha se centra a su derecha. */
        val panel: SurfacePanel? = null,
    ) : CarMapScene
}

enum class CarMapAction { ZOOM_IN, ZOOM_OUT, RECENTER }
