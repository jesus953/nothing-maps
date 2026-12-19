package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.model.GeocoderRepository
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceKind
import com.nothingmaps.core.model.SearchCategory
import com.nothingmaps.core.model.SearchResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/** Repo falso: cuenta llamadas a [reverse] para probar la cache, y devuelve lo que se le prepare por punto. */
private class FakeGeocoderRepository : GeocoderRepository {
    var callCount = 0
    var nextResult: Result<Place?> = Result.success(null)

    override suspend fun search(query: String, near: LatLng?, limit: Int): Result<List<SearchResult>> =
        Result.success(emptyList())

    override suspend fun searchCategory(category: SearchCategory, near: LatLng, limit: Int): Result<List<SearchResult>> =
        Result.success(emptyList())

    override suspend fun reverse(point: LatLng): Result<Place?> {
        callCount++
        return nextResult
    }
}

class ResolvePlaceNameUseCaseTest {

    private val olmar = LatLng(37.1524, -1.8945)

    private fun poi(name: String, position: LatLng, address: String? = null, locality: String? = null) = Place(
        id = "osm:N1", name = name, position = position, kind = PlaceKind.POI, address = address, locality = locality,
    )

    @Test
    fun poi_a_menos_de_40_m_usa_su_nombre() = runTest {
        val repo = FakeGeocoderRepository().apply {
            // ~22 m de olmar (0,0002° de latitud): dentro del radio de 40 m.
            nextResult = Result.success(poi("Fuente morisca de Olmar", LatLng(37.15260, -1.8945), locality = "Olmar"))
        }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("Fuente morisca de Olmar", useCase(olmar))
    }

    @Test
    fun poi_lejano_cae_a_la_direccion() = runTest {
        // A mas de 40 m del punto pedido: no es "el" lugar, se usa su calle.
        val lejos = LatLng(37.1524 + 0.001, -1.8945)
        val repo = FakeGeocoderRepository().apply {
            nextResult = Result.success(poi("Bar remoto", lejos, address = "Calle Real, s/n"))
        }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("Calle Real, s/n", useCase(olmar))
    }

    @Test
    fun direccion_con_numero_se_usa_tal_cual() = runTest {
        val direccion = Place(
            id = "osm:N2", name = "Calle Las Tiendas", position = olmar, kind = PlaceKind.DIRECCION,
            address = "Calle Las Tiendas, 12",
        )
        val repo = FakeGeocoderRepository().apply { nextResult = Result.success(direccion) }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("Calle Las Tiendas, 12", useCase(olmar))
    }

    @Test
    fun calle_sin_direccion_usa_su_nombre() = runTest {
        val calle = Place(id = "osm:W1", name = "Calle Cañada", position = olmar, kind = PlaceKind.CALLE)
        val repo = FakeGeocoderRepository().apply { nextResult = Result.success(calle) }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("Calle Cañada", useCase(olmar))
    }

    @Test
    fun localidad_sin_nada_mas_usa_su_nombre() = runTest {
        val localidad = Place(id = "osm:R1", name = "Olmar", position = olmar, kind = PlaceKind.LOCALIDAD)
        val repo = FakeGeocoderRepository().apply { nextResult = Result.success(localidad) }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("Olmar", useCase(olmar))
    }

    @Test
    fun sin_resultado_cae_a_coordenadas_formateadas() = runTest {
        val repo = FakeGeocoderRepository().apply { nextResult = Result.success(null) }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("37,15240, −1,89450", useCase(olmar))
    }

    @Test
    fun fallo_de_red_cae_a_coordenadas_y_no_se_cachea() = runTest {
        val repo = FakeGeocoderRepository().apply { nextResult = Result.failure(java.net.UnknownHostException()) }
        val useCase = ResolvePlaceNameUseCase(repo)

        assertEquals("37,15240, −1,89450", useCase(olmar))
        assertEquals("37,15240, −1,89450", useCase(olmar))
        assertEquals(2, repo.callCount)   // sin red: se reintenta cada vez, no se guarda en cache
    }

    @Test
    fun cachea_por_celda_de_unos_20_m_y_no_repite_la_peticion() = runTest {
        val repo = FakeGeocoderRepository().apply {
            nextResult = Result.success(poi("Fuente morisca de Olmar", olmar, locality = "Olmar"))
        }
        val useCase = ResolvePlaceNameUseCase(repo)

        val muyCerca = LatLng(olmar.lat + 0.00003, olmar.lon)   // ~3 m: misma celda de ~20 m
        assertEquals("Fuente morisca de Olmar", useCase(olmar))
        assertEquals("Fuente morisca de Olmar", useCase(muyCerca))
        assertEquals(1, repo.callCount)
    }

    @Test
    fun celda_distinta_pide_de_nuevo() = runTest {
        val repo = FakeGeocoderRepository().apply {
            nextResult = Result.success(poi("Fuente morisca de Olmar", olmar, locality = "Olmar"))
        }
        val useCase = ResolvePlaceNameUseCase(repo)

        val lejos = LatLng(olmar.lat + 0.01, olmar.lon)   // ~1,1 km: celda distinta
        useCase(olmar)
        useCase(lejos)

        assertEquals(2, repo.callCount)
    }

    @Test
    fun formatea_coordenadas_con_coma_y_signo_menos() {
        assertEquals("37,15240, −1,89450", CoordsFormat.format(LatLng(37.1524, -1.8945)))
        assertEquals("0,00000, 0,00000", CoordsFormat.format(LatLng(0.0, 0.0)))
    }
}
