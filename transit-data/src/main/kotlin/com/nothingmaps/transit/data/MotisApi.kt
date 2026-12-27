package com.nothingmaps.transit.data

import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Cliente Retrofit de Transitous (MOTIS v6, `https://api.transitous.org/`). Base URL en di/TransitModule.
 * Parámetros según `motis-openapi.yaml`; las listas van separadas por comas (`explode: false`).
 * Coordenadas siempre como «lat,lon» con punto decimal.
 */
interface MotisApi {

    /** Rutas puerta a puerta. Límite del servidor: unas 720 al día por cliente; solo bajo demanda. */
    @GET("api/v6/plan")
    suspend fun plan(
        @Query("fromPlace") fromPlace: String,
        @Query("toPlace") toPlace: String,
        @Query("time") time: String?,
        @Query("arriveBy") arriveBy: Boolean?,
        @Query("pageCursor") pageCursor: String?,
        @Query("numItineraries") numItineraries: Int?,
        @Query("detailedTransfers") detailedTransfers: Boolean?,
        @Query("transitModes") transitModes: String?,
        @Query("language") language: String?,
    ): MotisPlanResponse

    /** Próximas salidas de una parada (por id) o de las paradas alrededor de un punto. */
    @GET("api/v6/stoptimes")
    suspend fun stoptimes(
        @Query("stopId") stopId: String?,
        @Query("center") center: String?,
        @Query("radius") radius: Int?,
        @Query("exactRadius") exactRadius: Boolean?,
        @Query("n") n: Int,
        @Query("mode") mode: String?,
        @Query("withAlerts") withAlerts: Boolean,
        @Query("language") language: String?,
    ): MotisStopTimesResponse

    /**
     * Paradas de un recuadro. La especificación llama a `min` «lower right» y a `max` «upper left», pero lo que
     * funciona (comprobado en vivo) es `min = sur,oeste` y `max = norte,este`. El filtro `modes` se ignora.
     */
    @GET("api/v6/map/stops")
    suspend fun mapStops(
        @Query("min") min: String,
        @Query("max") max: String,
        @Query("language") language: String?,
    ): List<MotisPlace>

    /** Rutas (líneas) que pasan por una parada, sin horas. */
    @GET("api/v6/stop")
    suspend fun stop(
        @Query("stopId") stopId: String?,
        @Query("center") center: String?,
        @Query("radius") radius: Int?,
        @Query("exactRadius") exactRadius: Boolean?,
        @Query("language") language: String?,
    ): MotisStopResponse
}
