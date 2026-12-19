package com.nothingmaps.feature.search.data

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * API de lectura de OpenStreetMap (https://api.openstreetmap.org/api/0.6/{node|way|relation}/{id}.json): trae las
 * etiquetas del elemento, que Photon no devuelve (horario, teléfono, web…). Uso ligero y con User-Agent propio,
 * como pide la política de la API.
 */
interface OsmApi {
    @GET("api/0.6/{type}/{id}.json")
    suspend fun element(@Path("type") type: String, @Path("id") id: Long): OsmElementsResponse
}

@Serializable
data class OsmElementsResponse(val elements: List<OsmElement> = emptyList())

@Serializable
data class OsmElement(
    val type: String? = null,
    val id: Long? = null,
    val tags: Map<String, String> = emptyMap(),
)
