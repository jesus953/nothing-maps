package com.nothingmaps.feature.auto.navigation

import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarText
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.feature.auto.icons.CarIcons
import com.nothingmaps.feature.auto.mapping.CarDistanceMapper
import com.nothingmaps.feature.auto.mapping.CarManeuverMapper
import java.time.ZoneId
import java.util.TimeZone
import kotlin.math.roundToLong

/**
 * `NavigationState` → modelos de car-app (plan-auto.md §2.6): el `Trip` de `NavigationManager.updateTrip` (clúster y
 * HUD) y las piezas que la pantalla reutiliza en su `NavigationTemplate` (pasos y `TravelEstimate`).
 *
 * - `Step` actual y siguiente: cue = la vía (o la instrucción), road = la vía, maniobra con el icono de matriz de puntos.
 * - `TravelEstimate` al paso (tiempo proporcional a la distancia) y al destino (`DateTimeWithZone` desde `etaEpochMs`).
 * - `Destination(name = destinationTitle)`; `setLoading(true)` sin pasos mientras se recalcula (car-app no admite
 *   pasos en un `Trip` cargando).
 *
 * [icon] es inyectable para los tests (el de verdad rasteriza un bitmap).
 */
class CarTripMapper(
    private val icon: (ManeuverKind, CarIcons.ManeuverIconSlot) -> CarIcon? = CarIcons::maneuverIcon,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val format: FormatUseCase = FormatUseCase(),
) {

    fun trip(state: NavigationState, nowMs: Long): Trip = trip(CarNavUiMapper.map(state, null, format, nowMs), nowMs)

    fun trip(ui: CarNavUiState, nowMs: Long): Trip {
        val builder = Trip.Builder()
            .addDestination(destination(ui), destinationEstimate(ui, nowMs))
        ui.currentRoad?.let(builder::setCurrentRoad)
        if (ui.loading) return builder.setLoading(true).build()
        val step = ui.step
        if (step != null && !ui.arrived) {
            builder.addStep(step(step, CarIcons.ManeuverIconSlot.MANEUVER_CARD), stepEstimate(ui, ui.distanceToManeuverM, nowMs))
            ui.next?.let { next ->
                builder.addStep(step(next, CarIcons.ManeuverIconSlot.NEXT_STEP), stepEstimate(ui, ui.distanceToManeuverM + step.afterM, nowMs))
            }
        }
        return builder.build()
    }

    /** Paso de car-app con su maniobra (tipo para clúster/HUD + icono de matriz sin tinte, D-35). */
    fun step(step: CarStepUi, slot: CarIcons.ManeuverIconSlot): Step {
        val maneuver = CarManeuverMapper.map(
            kind = step.kind,
            exitNumber = step.exitNumber,
            clockwise = step.clockwise,
            isFirst = step.index == 0,
            icon = icon(step.kind, slot),
        )
        val builder = Step.Builder().setManeuver(maneuver)
        if (step.cue.isNotBlank()) builder.setCue(step.cue)
        step.road?.takeIf(String::isNotBlank)?.let(builder::setRoad)
        return builder.build()
    }

    /** Estimación al destino (la de la plantilla y la del `Trip`); [tripText] es la línea extra (tramo, recálculo). */
    fun destinationEstimate(ui: CarNavUiState, nowMs: Long, tripText: String? = null): TravelEstimate {
        val builder = TravelEstimate.Builder(CarDistanceMapper.map(ui.remaining), dateTime(ui.etaEpochMs.takeIf { it > 0 } ?: nowMs))
            .setRemainingTimeSeconds(ui.remainingS.roundToLong().coerceAtLeast(0))
        tripText?.takeIf(String::isNotBlank)?.let { builder.setTripText(CarText.create(it)) }
        return builder.build()
    }

    /** Estimación hasta un paso a [distanceM]: el tiempo, en proporción a lo que queda de ruta. */
    fun stepEstimate(ui: CarNavUiState, distanceM: Double, nowMs: Long): TravelEstimate {
        val d = distanceM.coerceAtLeast(0.0)
        val seconds = if (ui.remainingM > 0.0) (ui.remainingS * (d / ui.remainingM)).coerceIn(0.0, ui.remainingS) else 0.0
        return TravelEstimate.Builder(CarDistanceMapper.fromMeters(d, format), dateTime(nowMs + (seconds * 1000).roundToLong()))
            .setRemainingTimeSeconds(seconds.roundToLong())
            .build()
    }

    private fun destination(ui: CarNavUiState): Destination =
        Destination.Builder().setName(ui.destinationTitle.ifBlank { DEFAULT_DESTINATION }).build()

    private fun dateTime(epochMs: Long): DateTimeWithZone = DateTimeWithZone.create(epochMs, TimeZone.getTimeZone(zone))

    private companion object {
        /** Nombre del destino en el clúster/HUD cuando la ruta no trae uno. */
        val DEFAULT_DESTINATION: String get() = tr(es = "Destino", en = "Destination", pt = "Destino")
    }
}
