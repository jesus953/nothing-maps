package com.nothingmaps.feature.search.data

import retrofit2.http.GET
import retrofit2.http.Query

/** Cliente Retrofit de Photon (D-26): `lang=es` con reintento sin `lang` si el servidor lo rechaza. */
interface PhotonApi {
    @GET("api/")
    suspend fun search(
        @Query("q") query: String?,
        @Query("lat") lat: Double?,
        @Query("lon") lon: Double?,
        @Query("lang") lang: String?,
        @Query("limit") limit: Int,
        @Query("osm_tag") osmTag: String? = null,
        /** Nivel de zoom del sesgo de cercanía (14 ≈ barrio/pueblo; con 16, el valor por defecto, gana lo lejano). */
        @Query("zoom") zoom: Int? = null,
        /** Peso del sesgo: 0,2 (el de Photon) deja ganar al texto exacto; con 0,5 o más las coincidencias flojas cercanas adelantan. */
        @Query("location_bias_scale") locationBiasScale: Double? = null,
    ): PhotonFeatureCollection

    /**
     * Reverse; con [osmTag] y [radiusKm] devuelve los elementos de esa clase más cercanos al punto sin mirar el nombre
     * (lo que no consigue `api/` con `q`: las gasolineras que no se llaman «gasolinera»).
     */
    @GET("reverse")
    suspend fun reverse(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("osm_tag") osmTag: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("radius") radiusKm: Int? = null,
    ): PhotonFeatureCollection
}
