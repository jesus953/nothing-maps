package com.nothingmaps.feature.auto.navigation

import androidx.activity.OnBackPressedCallback
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.map.surface.SurfacePanel
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.feature.auto.R
import com.nothingmaps.feature.auto.map.CarMap
import com.nothingmaps.feature.auto.map.CarMapActions
import com.nothingmaps.feature.auto.map.CarMapScene
import kotlin.math.roundToInt

/**
 * Resumen al llegar (petición del cliente, DHU 8-oct): como la hoja del móvil, el mapa se aleja hasta enseñar el
 * recorrido hecho entero y al lado va nuestra tarjeta ([SurfacePanel.TripSummary] → `CarTripSummaryCard`, el estilo de
 * la `TripSummarySheet` del móvil) con distancia, tiempo y velocidades media y máxima y «Cerrar», que termina el viaje
 * y vuelve a Inicio (Atrás y el «Cerrar» de la tira del host hacen lo mismo). Nada de la tarjeta de Android Auto: la
 * plantilla es `NavigationTemplate` de solo mapa.
 */
class CarTripSummaryScreen(
    carContext: CarContext,
    private val carMap: CarMap,
    private val destination: String,
    private val summary: TripSummary,
    mode: TravelMode,
    /** La ruta planeada, por si la traza real tiene menos de dos puntos (GPS simulado sin fixes, p. ej.). */
    plannedGeometry: List<LatLng>,
    private val onClose: () -> Unit,
) : Screen(carContext) {

    private val format = FormatUseCase()

    init {
        carContext.onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onClose()
        })
        val trace = summary.track.takeIf { it.size >= 2 } ?: plannedGeometry
        trace.lastOrNull()?.let { end ->
            // La escena de vista previa encaja la línea a la derecha de la tarjeta: el «zoom out» del resumen del móvil.
            val routes = if (trace.size >= 2) {
                listOf(RouteDisplay(id = TRACE_ID, mode = mode, geometry = trace, role = RouteRole.PRINCIPAL))
            } else {
                emptyList()
            }
            val scene = CarMapScene.Preview(routes = routes, destination = end, panel = panel())
            carMap.setScene(scene)
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) = carMap.setScene(scene.copy(panel = null))
            })
        }
    }

    override fun onGetTemplate(): Template {
        val close = Action.Builder()
            .setTitle(carContext.getString(R.string.car_cerrar))
            .setOnClickListener { onClose() }
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(close).build())
            .apply { CarMapActions.strip(carContext, carMap)?.let(::setMapActionStrip) }
            .setPanModeListener(CarMapActions.panModeListener)
            .build()
    }

    private fun panel(): SurfacePanel.TripSummary {
        val title = carContext.getString(R.string.car_has_llegado) + destination.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
        return SurfacePanel.TripSummary(
            title = title,
            sectionLabel = carContext.getString(R.string.car_resumen_titulo),
            stats = stats(),
            closeLabel = carContext.getString(R.string.car_cerrar),
            onClose = onClose,
        )
    }

    /** Los 4 datos como el resumen del móvil (`TripSummary.toStats`): valor y unidad aparte, tiempo en movimiento. */
    private fun stats(): List<Pair<String, String>> {
        val (distanceValue, distanceUnit) = format.distanceParts(summary.distanceM)
        val minutes = (summary.movingTimeS / 60.0).roundToInt()
        val time = if (minutes < 60) {
            minutes.toString() to "min"
        } else {
            "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}" to "h"
        }
        return listOf(
            distanceValue to distanceUnit,
            time,
            format.speed(summary.avgSpeedKmh) to carContext.getString(R.string.car_resumen_media_corta),
            format.speed(summary.maxSpeedKmh) to carContext.getString(R.string.car_resumen_maxima_corta),
        )
    }

    private companion object {
        const val TRACE_ID = "viaje-hecho"
    }
}
