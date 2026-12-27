package com.nothingmaps.core.map

import com.nothingmaps.core.model.PoiCategory

/**
 * Replica en Kotlin el `match` de `class`/`subclass` de la capa `pois` de `nothing-dark.json` (§6 #22),
 * para que el POI devuelto por `queryRenderedFeatures` lleve la misma [PoiCategory] que su icono.
 * `subclass` manda; si no hay match se cae a `class`. Sin match -> null (POIs sin icono no llegan aqui:
 * la propia capa de estilo ya los excluye del filtro).
 */
internal fun poiCategoryFor(osmClass: String?, osmSubclass: String?): PoiCategory? {
    when (osmSubclass) {
        "viewpoint" -> return PoiCategory.MIRADOR
        "marketplace", "mall", "department_store" -> return PoiCategory.MERCADO
        "supermarket", "convenience", "greengrocer" -> return PoiCategory.SUPER
        "beach_resort" -> return PoiCategory.PLAYA
        "bus_stop", "bus_station" -> return PoiCategory.BUS
        // Transporte público. `station` es de dos clases (tren o teleférico); los accesos van en `pois-accesos`.
        "subway", "subway_entrance" -> return PoiCategory.METRO
        "station", "halt" -> when (osmClass) {
            "railway" -> return PoiCategory.TREN
            "aerialway" -> return PoiCategory.TELEFERICO
        }
        "train_station_entrance" -> return PoiCategory.TREN
        "tram_stop" -> return PoiCategory.TRANVIA
        "ferry_terminal" -> return PoiCategory.FERRY
        "ruins", "castle", "fort" -> return PoiCategory.CASTILLO
        // Correos y oficinas (icono `ayuntamiento` en el mapa): sin categoría propia; la ficha afina la etiqueta con OSM.
        "post_office", "telecommunication", "estate_agent", "insurance", "travel_agent", "lawyer", "notary", "accountant",
        "financial" -> return PoiCategory.OTRO
    }
    return when (osmClass) {
        "castle", "sally_port" -> PoiCategory.CASTILLO
        "monument", "attraction" -> PoiCategory.MONUMENTO
        "museum", "art_gallery", "theatre" -> PoiCategory.MUSEO
        "bank", "atm" -> PoiCategory.BANCO
        "lodging", "campsite" -> PoiCategory.HOTEL
        "shop", "clothing_store", "hairdresser", "laundry", "car", "bicycle", "music", "cinema", "escape_game" -> PoiCategory.TIENDA
        "parking", "bicycle_parking", "motorcycle_parking" -> PoiCategory.PARKING
        "place_of_worship" -> PoiCategory.IGLESIA
        "town_hall" -> PoiCategory.AYUNTAMIENTO
        "cafe", "ice_cream", "bakery" -> PoiCategory.CAFE
        "grocery", "butcher", "alcohol_shop" -> PoiCategory.SUPER
        "pharmacy" -> PoiCategory.FARMACIA
        "fuel" -> PoiCategory.GASOLINERA
        "bus" -> PoiCategory.BUS
        "hospital", "doctors", "dentist", "veterinary" -> PoiCategory.SALUD
        "beach" -> PoiCategory.PLAYA
        "restaurant", "fast_food", "food_court" -> PoiCategory.RESTAURANTE
        "bar", "beer" -> PoiCategory.BAR
        "school", "college", "university", "kindergarten" -> PoiCategory.COLEGIO
        "park", "zoo", "aquarium", "theme_park", "water_park" -> PoiCategory.PARQUE
        else -> null
    }
}
