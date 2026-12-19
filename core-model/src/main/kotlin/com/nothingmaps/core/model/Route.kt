package com.nothingmaps.core.model

data class Waypoint(val position: LatLng, val name: String, val isCurrentLocation: Boolean = false,
                    val placeId: String? = null)
data class RouteOptions(
    val avoidTolls: Boolean = false, val avoidHighways: Boolean = false, val avoidFerries: Boolean = false,
    val preferCycleways: Boolean = true,   // bicycle.use_roads = 0.2
    val useHills: Double = 0.5,
)
data class RouteRequest(
    val origin: Waypoint, val destination: Waypoint, val mode: TravelMode,
    val options: RouteOptions = RouteOptions(),
    val headingDeg: Float? = null,         // recálculo: evita mandar a dar la vuelta
    val alternates: Int = 0,               // 1 en coche desde el planificador
)

data class Maneuver(
    val kind: ManeuverKind,
    val instruction: String,          // texto propio es-ES (§9.7), de ManeuverTextBuilder
    val streetName: String?,
    val distanceM: Double,            // longitud del tramo que sigue a la maniobra
    val durationS: Double,
    val point: LatLng,
    val offsetM: Double,              // distancia desde el inicio de la ruta hasta la maniobra
    val shapeIndex: Int,
    val bearingBefore: Int?, val bearingAfter: Int?,
    val exitNumber: Int? = null,
    val isSteps: Boolean = false,
    val roundaboutClockwise: Boolean = false,   // España: antihorario
)
data class Leg(val lengthM: Double, val durationS: Double, val maneuverRange: IntRange)

data class ElevationSample(val distanceM: Double, val elevationM: Double)
data class ElevationProfile(val samples: List<ElevationSample>, val minM: Double, val maxM: Double,
                            val ascentM: Double, val descentM: Double, val maxGradePct: Double)

enum class EdgeUse { CARRETERA, CARRIL_BICI, ACERA, PEATONAL, SENDERO, PISTA, ESCALERAS, FERRY, OTRO }
data class RouteSegmentInfo(val startM: Double, val endM: Double, val use: EdgeUse,
                            val paved: Boolean?, val cobblestone: Boolean, val speedLimitKmh: Int?)
data class RouteAttributes(val segments: List<RouteSegmentInfo>)   // extensión: val RouteAttributes.cycleLaneM

data class Route(
    val id: String,
    val mode: TravelMode,
    val origin: Waypoint, val destination: Waypoint,
    val geometry: List<LatLng>,
    val lengthM: Double, val durationS: Double,
    val legs: List<Leg>,
    val maneuvers: List<Maneuver>,          // ya fusionados los tramos < 25 m y las rotondas 26+27
    val elevation: ElevationProfile? = null,
    val attributes: RouteAttributes? = null,
    val isAlternative: Boolean = false,
    val summaryName: String? = null,        // «por Avenida del Mar» (alternativa)
)
// La hora de llegada NO se guarda (caduca): FormatUseCase.arrival(now, durationS) al pintar (D-11b).
