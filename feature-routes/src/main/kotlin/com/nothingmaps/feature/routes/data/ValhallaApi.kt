package com.nothingmaps.feature.routes.data

import retrofit2.http.Body
import retrofit2.http.POST

/** Cliente Retrofit de Valhalla (servidor publico FOSSGIS). Base URL en di/RoutingModule. */
interface ValhallaApi {
    @POST("route")
    suspend fun route(@Body body: ValhallaRouteRequestBody): ValhallaRouteResponse

    @POST("height")
    suspend fun height(@Body body: ValhallaHeightRequestBody): ValhallaHeightResponse

    @POST("trace_attributes")
    suspend fun traceAttributes(@Body body: ValhallaTraceAttributesRequestBody): ValhallaTraceAttributesResponse
}
