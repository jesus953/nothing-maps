package com.nothingmaps.feature.auto

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SavedPlace
import com.nothingmaps.core.model.SavedPlacesRepository
import com.nothingmaps.core.model.SpecialPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

/** Casa y Trabajo dichos en inglés o portugués (en español, las expresiones de siempre). */
class CarDestinationResolverI18nTest {

    private val casa = Place(id = "osm:1", name = "Casa", position = LatLng(37.0, -1.8), kind = PlaceKind.DIRECCION)
    private val trabajo = Place(id = "osm:2", name = "Oficina", position = LatLng(37.1, -1.9), kind = PlaceKind.POI)
    private val saved: SavedPlacesRepository = java.lang.reflect.Proxy.newProxyInstance(
        SavedPlacesRepository::class.java.classLoader,
        arrayOf(SavedPlacesRepository::class.java),
    ) { _, method, _ ->
        if (method.name == "special") {
            flowOf(
                mapOf(
                    SpecialPlace.CASA to SavedPlace(casa, emptySet(), SpecialPlace.CASA, null, 0L),
                    SpecialPlace.TRABAJO to SavedPlace(trabajo, emptySet(), SpecialPlace.TRABAJO, null, 0L),
                ),
            )
        } else {
            error("no usado: ${method.name}")
        }
    } as SavedPlacesRepository

    private suspend fun special(lang: Lang, text: String): Place? {
        Lang.forced = lang
        try {
            return CarDestinationResolver.special(saved, text)
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun ingles() = runTest {
        assertEquals(casa, special(Lang.EN, "take me home"))
        assertEquals(casa, special(Lang.EN, "take me to my home"))
        assertEquals(casa, special(Lang.EN, "Navigate home"))
        assertEquals(trabajo, special(Lang.EN, "go to work"))
        assertEquals(casa, special(Lang.EN, "llévame a casa"))
        assertNull(special(Lang.EN, "Home Depot"))
    }

    @Test
    fun portugues() = runTest {
        assertEquals(casa, special(Lang.PT, "me leve para casa"))
        assertEquals(trabajo, special(Lang.PT, "ir para o trabalho"))
        assertEquals(casa, special(Lang.PT_PT, "leva-me a casa"))
    }

    @Test
    fun espanol_como_siempre() = runTest {
        assertEquals(casa, special(Lang.ES, "Llévame a casa"))
        assertEquals(trabajo, special(Lang.ES, "al trabajo"))
        assertNull(special(Lang.ES, "take me home"))
    }
}
