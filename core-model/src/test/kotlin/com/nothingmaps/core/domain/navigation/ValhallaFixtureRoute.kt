package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.Polyline6
import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.domain.ValhallaManeuverMap
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Leg
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.Waypoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Lector minimo de las fixtures reales de Valhalla en testdata/valhalla/ (T3.2), solo para construir un
// Route de prueba para el motor de navegacion (T6.1): no reemplaza a ValhallaRoutingRepository, que vive
// en :feature-routes (core-model no depende de ese modulo) y ya se prueba en su propio test.

@Serializable
private data class FxManeuver(
    val type: Int,
    @SerialName("street_names") val streetNames: List<String>? = null,
    val time: Double = 0.0,
    val length: Double = 0.0,
    @SerialName("begin_shape_index") val beginShapeIndex: Int = 0,
    @SerialName("bearing_before") val bearingBefore: Int? = null,
    @SerialName("bearing_after") val bearingAfter: Int? = null,
    @SerialName("roundabout_exit_count") val roundaboutExitCount: Int? = null,
)

@Serializable
private data class FxSummary(val time: Double, val length: Double)

@Serializable
private data class FxLeg(val maneuvers: List<FxManeuver>, val shape: String)

@Serializable
private data class FxTrip(val legs: List<FxLeg>, val summary: FxSummary)

@Serializable
private data class FxResponse(val trip: FxTrip)

private val fixtureJson = Json { ignoreUnknownKeys = true }

/** Olmar (origen) -> Nira (destino) real, brief §2 / T3.2. */
val OLMAR = Waypoint(LatLng(37.1524, -1.8945), "Olmar")
val NIRA = Waypoint(LatLng(37.2436, -1.8591), "Nira")

/** Construye un [Route] a partir de una fixture real grabada en testdata/valhalla/<fixtureName>. */
fun loadValhallaFixtureRoute(
    fixtureName: String,
    mode: TravelMode,
    origin: Waypoint = OLMAR,
    destination: Waypoint = NIRA,
): Route {
    val stream = object {}.javaClass.classLoader!!.getResourceAsStream("valhalla/$fixtureName")
        ?: error("No se encuentra el fixture valhalla/$fixtureName")
    val text = stream.readBytes().toString(Charsets.UTF_8)
    val trip = fixtureJson.decodeFromString<FxResponse>(text).trip
    val leg = trip.legs.first()
    val geometry = Polyline6.decode(leg.shape)
    val routeGeometry = RouteGeometry(geometry)
    val maneuvers = leg.maneuvers.map { m ->
        val idx = m.beginShapeIndex.coerceIn(0, geometry.size - 1)
        val point = geometry[idx]
        val hint = idx.coerceIn(0, (geometry.size - 2).coerceAtLeast(0))
        val offsetM = routeGeometry.project(point, fromIndexHint = hint).alongM
        Maneuver(
            kind = ValhallaManeuverMap.kind(m.type),
            instruction = "",
            streetName = m.streetNames?.firstOrNull(),
            distanceM = m.length * 1000.0,
            durationS = m.time,
            point = point,
            offsetM = offsetM,
            shapeIndex = m.beginShapeIndex,
            bearingBefore = m.bearingBefore,
            bearingAfter = m.bearingAfter,
            exitNumber = m.roundaboutExitCount,
        )
    }
    val lengthM = trip.summary.length * 1000.0
    return Route(
        id = "fixture-$fixtureName",
        mode = mode,
        origin = origin,
        destination = destination,
        geometry = geometry,
        lengthM = lengthM,
        durationS = trip.summary.time,
        legs = listOf(Leg(lengthM, trip.summary.time, maneuvers.indices)),
        maneuvers = maneuvers,
    )
}
