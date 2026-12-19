package com.nothingmaps.core.model

/** Punto geográfico WGS84. */
data class LatLng(val lat: Double, val lon: Double)

/** Caja delimitadora WGS84. */
data class BoundingBox(val south: Double, val west: Double, val north: Double, val east: Double)
