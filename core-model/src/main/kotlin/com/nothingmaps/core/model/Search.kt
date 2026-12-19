package com.nothingmaps.core.model

enum class SearchSource { GUARDADO, RECIENTE, REMOTO }
data class SearchResult(val place: Place, val distanceM: Double?, val source: SearchSource)
enum class SearchCategory(val poi: PoiCategory) { COMER(PoiCategory.RESTAURANTE), CAFES(PoiCategory.CAFE),
    GASOLINA(PoiCategory.GASOLINERA), FARMACIAS(PoiCategory.FARMACIA), APARCAR(PoiCategory.PARKING),
    SUPER(PoiCategory.SUPER), SALUD(PoiCategory.SALUD), PLAYAS(PoiCategory.PLAYA) }
