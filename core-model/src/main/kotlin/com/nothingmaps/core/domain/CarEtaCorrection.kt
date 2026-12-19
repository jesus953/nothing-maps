package com.nothingmaps.core.domain

import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode

/**
 * Corrige el tiempo de las rutas en coche de Valhalla en carreteras sin límite en OpenStreetMap (petición del cliente,
 * 8-oct). Sin `maxspeed`, Valhalla deduce la velocidad del tipo de vía y la densidad de la zona y en carreteras
 * secundarias se queda muy corto: una ruta real por secundarias daba 73 min (Google 55, OSRM 63) porque contaba dos
 * carreteras comarcales a 26 km/h. Regla: en tramos de al menos [MIN_STRETCH_M] por debajo de [MIN_SPEED_KMH] se cuenta
 * [MIN_SPEED_KMH] (una de ellas es 90 con 40 recomendada: 45 queda entre las dos). Los tramos cortos (calles, rotondas,
 * accesos) no se tocan. Solo coche; el camino no cambia, solo la duración (maniobras, tramos y total). Pura.
 */
object CarEtaCorrection {
    const val MIN_STRETCH_M = 2_000.0
    const val MIN_SPEED_KMH = 45.0

    fun apply(route: Route): Route {
        if (route.mode != TravelMode.COCHE) return route
        val minSpeedMps = MIN_SPEED_KMH / 3.6
        var changed = false
        val maneuvers = route.maneuvers.map { m ->
            val slowest = m.distanceM / minSpeedMps
            if (m.distanceM >= MIN_STRETCH_M && m.durationS > slowest) {
                changed = true
                m.copy(durationS = slowest)
            } else {
                m
            }
        }
        if (!changed) return route
        val saved = route.maneuvers.zip(maneuvers).sumOf { (before, after) -> before.durationS - after.durationS }
        val legs = route.legs.map { leg ->
            val legSaved = leg.maneuverRange
                .filter { it in route.maneuvers.indices }
                .sumOf { route.maneuvers[it].durationS - maneuvers[it].durationS }
            leg.copy(durationS = (leg.durationS - legSaved).coerceAtLeast(0.0))
        }
        return route.copy(
            maneuvers = maneuvers,
            legs = legs,
            durationS = (route.durationS - saved).coerceAtLeast(0.0),
        )
    }
}
