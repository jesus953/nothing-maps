package com.nothingmaps.feature.routes.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTOs de Valhalla (https://valhalla.github.io/valhalla/api/turn-by-turn/api-reference/), grabados en
// testdata/valhalla/ contra el servidor publico https://valhalla1.openstreetmap.de (brief SS2, T3.2).

// ---- /route: peticion ----

@Serializable
data class ValhallaLocation(
    val lat: Double,
    val lon: Double,
    val heading: Int? = null,
)

@Serializable
data class ValhallaAutoCostingOptions(
    @SerialName("use_highways") val useHighways: Double? = null,
    @SerialName("use_tolls") val useTolls: Double? = null,
    @SerialName("use_ferry") val useFerry: Double? = null,
)

@Serializable
data class ValhallaBicycleCostingOptions(
    @SerialName("use_roads") val useRoads: Double? = null,
    @SerialName("use_hills") val useHills: Double? = null,
    @SerialName("use_ferry") val useFerry: Double? = null,
)

@Serializable
data class ValhallaPedestrianCostingOptions(
    @SerialName("use_ferry") val useFerry: Double? = null,
)

@Serializable
data class ValhallaCostingOptions(
    val auto: ValhallaAutoCostingOptions? = null,
    val bicycle: ValhallaBicycleCostingOptions? = null,
    val pedestrian: ValhallaPedestrianCostingOptions? = null,
)

@Serializable
data class ValhallaRouteRequestBody(
    val locations: List<ValhallaLocation>,
    val costing: String,
    @SerialName("costing_options") val costingOptions: ValhallaCostingOptions? = null,
    val alternates: Int? = null,
    val units: String = "kilometers",
)

// ---- /route: respuesta ----

@Serializable
data class ValhallaRouteResponse(
    val trip: ValhallaTrip? = null,
    val alternates: List<ValhallaAlternate>? = null,
)

@Serializable
data class ValhallaAlternate(val trip: ValhallaTrip)

@Serializable
data class ValhallaTrip(
    val legs: List<ValhallaLeg>,
    val summary: ValhallaSummary,
    val status: Int? = null,
    @SerialName("status_message") val statusMessage: String? = null,
)

@Serializable
data class ValhallaLeg(
    val maneuvers: List<ValhallaManeuver>,
    val summary: ValhallaSummary,
    val shape: String,
)

@Serializable
data class ValhallaSummary(
    val time: Double,
    val length: Double,   // km (se pide units=kilometers)
)

@Serializable
data class ValhallaManeuver(
    val type: Int,
    val instruction: String? = null,
    @SerialName("street_names") val streetNames: List<String>? = null,
    val time: Double = 0.0,
    val length: Double = 0.0,   // km
    @SerialName("begin_shape_index") val beginShapeIndex: Int = 0,
    @SerialName("end_shape_index") val endShapeIndex: Int = 0,
    @SerialName("bearing_before") val bearingBefore: Int? = null,
    @SerialName("bearing_after") val bearingAfter: Int? = null,
    @SerialName("roundabout_exit_count") val roundaboutExitCount: Int? = null,
    @SerialName("travel_type") val travelType: String? = null,
)

/** Cuerpo de error de Valhalla en HTTP 400 (D-25 / T3.2: 442 -> SinRuta). */
@Serializable
data class ValhallaErrorBody(
    @SerialName("error_code") val errorCode: Int? = null,
    val error: String? = null,
    @SerialName("status_code") val statusCode: Int? = null,
)

// ---- /height ----

@Serializable
data class ValhallaHeightRequestBody(
    @SerialName("encoded_polyline") val encodedPolyline: String,
    @SerialName("resample_distance") val resampleDistance: Double,
    // Sin @EncodeDefault kotlinx.serialization no envía el valor por defecto y Valhalla responde
    // `height` en vez de `range_height`: la altimetría salía vacía.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault val range: Boolean = true,
)

@Serializable
data class ValhallaHeightResponse(
    @SerialName("range_height") val rangeHeight: List<List<Double>>? = null,
)

// ---- /trace_attributes ----

@Serializable
data class ValhallaAttributeFilters(
    val attributes: List<String>,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault val action: String = "include",
)

@Serializable
data class ValhallaTraceAttributesRequestBody(
    @SerialName("encoded_polyline") val encodedPolyline: String,
    val costing: String,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault @SerialName("shape_match") val shapeMatch: String = "map_snap",
    val filters: ValhallaAttributeFilters,
)

@Serializable
data class ValhallaEdge(
    val use: String? = null,
    val surface: String? = null,
    val length: Double? = null,   // km
    @SerialName("max_speed") val maxSpeed: Int? = null,
    @SerialName("road_class") val roadClass: String? = null,
    @SerialName("travel_mode") val travelMode: String? = null,
)

@Serializable
data class ValhallaTraceAttributesResponse(
    val edges: List<ValhallaEdge>? = null,
)
