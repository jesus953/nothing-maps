package com.nothingmaps.feature.search.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTOs de Photon (https://photon.komoot.io/), grabados en testdata/photon/ (brief SS2, D-26, T3.3).

@Serializable
data class PhotonFeatureCollection(val features: List<PhotonFeature> = emptyList())

@Serializable
data class PhotonFeature(
    val geometry: PhotonGeometry,
    val properties: PhotonProperties,
)

@Serializable
data class PhotonGeometry(val coordinates: List<Double> = emptyList())   // [lon, lat]

@Serializable
data class PhotonProperties(
    @SerialName("osm_id") val osmId: Long? = null,
    @SerialName("osm_type") val osmType: String? = null,   // "N" | "W" | "R"
    @SerialName("osm_key") val osmKey: String? = null,
    @SerialName("osm_value") val osmValue: String? = null,
    val type: String? = null,   // clasificacion de Photon: house/street/district/city/state/country/other...
    val name: String? = null,
    val street: String? = null,
    val housenumber: String? = null,
    val district: String? = null,
    val city: String? = null,
    val county: String? = null,
    val state: String? = null,
    val country: String? = null,
    val postcode: String? = null,
)
