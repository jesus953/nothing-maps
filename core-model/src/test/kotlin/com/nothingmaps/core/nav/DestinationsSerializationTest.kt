package com.nothingmaps.core.nav

import com.nothingmaps.core.model.TravelMode
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DestinationsSerializationTest {
    private val json = Json

    @Test
    fun plannerDest_ida_y_vuelta_con_valores() {
        val original = PlannerDest(
            destPlaceId = "osm:N123", destName = "Olmar", destLat = 37.0057, destLon = -1.8908,
            mode = TravelMode.BICI,
        )
        val decoded = json.decodeFromString<PlannerDest>(json.encodeToString(original))
        assertEquals(original, decoded)
    }

    @Test
    fun plannerDest_ida_y_vuelta_con_valores_por_defecto() {
        val original = PlannerDest()
        val decoded = json.decodeFromString<PlannerDest>(json.encodeToString(original))
        assertEquals(original, decoded)
        assertEquals(TravelMode.COCHE, decoded.mode)
    }

    @Test
    fun placeDest_ida_y_vuelta() {
        val original = PlaceDest(placeId = "osm:N123", name = "Castillo de Nira", lat = 37.24, lon = -1.86)
        val decoded = json.decodeFromString<PlaceDest>(json.encodeToString(original))
        assertEquals(original, decoded)
    }

    @Test
    fun stepsDest_ida_y_vuelta_para_las_dos_fuentes() {
        StepsSource.entries.forEach { source ->
            val original = StepsDest(source)
            val decoded = json.decodeFromString<StepsDest>(json.encodeToString(original))
            assertEquals(original, decoded)
        }
    }

    @Test
    fun searchDest_purpose_por_defecto_ida_y_vuelta() {
        val decoded = json.decodeFromString<SearchDest>(json.encodeToString(SearchDest()))
        assertEquals(SearchPurpose.DESTINO, decoded.purpose)
    }

    @Test
    fun exploreDest_y_navigationDest_son_objetos_serializables() {
        assertEquals(ExploreDest, json.decodeFromString<ExploreDest>(json.encodeToString(ExploreDest)))
        assertEquals(NavigationDest, json.decodeFromString<NavigationDest>(json.encodeToString(NavigationDest)))
    }
}
