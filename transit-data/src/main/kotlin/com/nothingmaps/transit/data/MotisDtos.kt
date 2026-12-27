package com.nothingmaps.transit.data

import kotlinx.serialization.Serializable

// DTOs de Transitous (MOTIS v6), solo con los campos que se usan; el resto se ignora (`ignoreUnknownKeys`).
// Los modos van como String y no como enum: si MOTIS añade uno nuevo, la respuesta se sigue leyendo.
// Horas en ISO-8601 UTC («2026-12-27T13:34:00Z»); cada parada trae su zona en `tz`.

/** Una parada, un punto de paso o el origen/destino de una ruta (`Place` en la especificación). */
@Serializable
data class MotisPlace(
    val name: String = "",
    val stopId: String? = null,
    val parentId: String? = null,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val tz: String? = null,
    val track: String? = null,
    val scheduledTrack: String? = null,
    val arrival: String? = null,
    val departure: String? = null,
    val scheduledArrival: String? = null,
    val scheduledDeparture: String? = null,
    val arrivalTimestampReason: String? = null,
    val departureTimestampReason: String? = null,
    val cancelled: Boolean? = null,
    val modes: List<String> = emptyList(),
)

@Serializable
data class MotisEncodedPolyline(
    val points: String = "",
    val precision: Int = 6,
    val length: Int = 0,
)

@Serializable
data class MotisAlert(
    val headerText: String = "",
    val descriptionText: String = "",
)

@Serializable
data class MotisLeg(
    val mode: String,
    val from: MotisPlace,
    val to: MotisPlace,
    val startTime: String,
    val endTime: String,
    val scheduledStartTime: String? = null,
    val scheduledEndTime: String? = null,
    val realTime: Boolean = false,
    /** Solo en tramos a pie con trazado (con `detailedTransfers=false` los transbordos no lo traen). */
    val distance: Double? = null,
    val headsign: String? = null,
    val agencyName: String? = null,
    val routeShortName: String? = null,
    val routeLongName: String? = null,
    val tripShortName: String? = null,
    val displayName: String? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val cancelled: Boolean? = null,
    val intermediateStops: List<MotisPlace>? = null,
    val legGeometry: MotisEncodedPolyline? = null,
    val alerts: List<MotisAlert>? = null,
)

@Serializable
data class MotisItinerary(
    val startTime: String,
    val endTime: String,
    val legs: List<MotisLeg> = emptyList(),
)

@Serializable
data class MotisPlanResponse(
    val itineraries: List<MotisItinerary> = emptyList(),
    /** Rutas solo a pie (`directModes=WALK`, por defecto): MOTIS descarta las de transporte más lentas que estas. */
    val direct: List<MotisItinerary> = emptyList(),
    val previousPageCursor: String? = null,
    val nextPageCursor: String? = null,
)

/** Una línea (ruta GTFS) que pasa por una parada. Ojo: hay empresas que dan una ruta por sentido o por tren. */
@Serializable
data class MotisRoute(
    val routeId: String = "",
    val routeShortName: String = "",
    val routeLongName: String = "",
    val mode: String = "",
    val agencyName: String = "",
    val routeColor: String? = null,
    val routeTextColor: String? = null,
)

@Serializable
data class MotisStopResponse(
    val place: MotisPlace? = null,
    val routes: List<MotisRoute> = emptyList(),
)

@Serializable
data class MotisStopTime(
    val place: MotisPlace,
    val mode: String,
    val realTime: Boolean = false,
    val headsign: String = "",
    val agencyName: String = "",
    val routeShortName: String = "",
    val routeLongName: String = "",
    val tripShortName: String = "",
    val displayName: String = "",
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    /** `NOT_ALLOWED` = no se puede subir (p. ej. el vehículo acaba aquí): no es una salida para el viajero. */
    val pickupDropoffType: String? = null,
    val cancelled: Boolean = false,
    val tripCancelled: Boolean = false,
)

@Serializable
data class MotisStopTimesResponse(
    val stopTimes: List<MotisStopTime> = emptyList(),
    val place: MotisPlace? = null,
    val previousPageCursor: String? = null,
    val nextPageCursor: String? = null,
)
