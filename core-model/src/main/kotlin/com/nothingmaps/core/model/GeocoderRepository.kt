package com.nothingmaps.core.model

interface GeocoderRepository {
    suspend fun search(query: String, near: LatLng?, limit: Int = 10): Result<List<SearchResult>>
    suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int = 20): Result<List<SearchResult>>
    suspend fun reverse(point: LatLng): Result<Place?>
}
interface PlaceDetailsRepository { suspend fun details(place: Place): Result<PlaceDetails> }

/** Lugares vistos (búsqueda, mapa) para pasar solo el id por navegación. Implementación en memoria. */
interface PlaceCache { fun put(place: Place); fun get(id: String): Place? }
