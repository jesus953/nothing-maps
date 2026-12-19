package com.nothingmaps.core.domain.routes

import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceCache
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Lugares vistos (busqueda, mapa) para pasar solo el id por navegacion (brief SS2.1); en memoria. */
@Singleton
class InMemoryPlaceCache @Inject constructor() : PlaceCache {
    private val places = ConcurrentHashMap<String, Place>()

    override fun put(place: Place) {
        places[place.id] = place
    }

    override fun get(id: String): Place? = places[id]
}
