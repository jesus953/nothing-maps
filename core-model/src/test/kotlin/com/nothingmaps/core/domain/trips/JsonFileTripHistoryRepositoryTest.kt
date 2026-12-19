package com.nothingmaps.core.domain.trips

import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/** Historial de viajes en JSON (D-41): guarda, recupera tras «cerrar la app», sustituye por id, borra y aguanta un fichero roto. */
class JsonFileTripHistoryRepositoryTest {

    private val dir: File = Files.createTempDirectory("trips").toFile()
    private val file = File(dir, "trips/history.json")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    // Traza a pie de 3000 puntos (sin simplificar) con altimetría.
    private val track = List(3_000) { i -> LatLng(37.15 + i * 2.7e-5, -1.89 + (i % 7) * 1.3e-6) }
    private val summary = TripSummary(
        distanceM = 8_100.0,
        movingTimeS = 5_820.0,
        elapsedS = 6_300.0,
        avgSpeedKmh = 5.01,
        maxSpeedKmh = 7.3,
        track = track,
    )
    private val elevation = ElevationProfile(
        samples = listOf(ElevationSample(0.0, 12.0), ElevationSample(20.0, 14.5), ElevationSample(40.0, 13.0)),
        minM = 12.0,
        maxM = 14.5,
        ascentM = 2.5,
        descentM = 1.5,
        maxGradePct = 12.5,
    )

    private fun trip(id: String, endedAtMs: Long, mode: TravelMode = TravelMode.PIE, withElevation: Boolean = false): SavedTrip =
        summary.toSavedTrip(
            id = id,
            mode = mode,
            endedAtMs = endedAtMs,
            arrived = true,
            destinationName = "Playa de los Muertos",
            elevation = if (withElevation) elevation else null,
        )

    private fun repo(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        JsonFileTripHistoryRepository(file, StandardTestDispatcher(scheduler))

    @Test
    fun guarda_y_recupera_tras_reabrir_la_app() = runTest {
        repo(testScheduler).save(trip("a", endedAtMs = 1_000_000L, withElevation = true))

        // Otra instancia sobre el mismo fichero = la app cerrada y vuelta a abrir.
        val reopened = repo(testScheduler)
        val saved = reopened.get("a")!!

        assertEquals(trip("a", endedAtMs = 1_000_000L, withElevation = true), saved)
        assertEquals(TravelMode.PIE, saved.mode)
        assertEquals(1_000_000L - 6_300_000L, saved.startedAtMs)
        assertEquals(elevation, saved.elevation)
        // La traza entera, con la precisión de polyline6 (1e-6 grados ≈ 0,1 m).
        val decoded = saved.track
        assertEquals(track.size, decoded.size)
        decoded.zip(track).forEach { (d, t) ->
            assertEquals(t.lat, d.lat, 1e-6)
            assertEquals(t.lon, d.lon, 1e-6)
        }
    }

    @Test
    fun lista_del_mas_reciente_al_mas_antiguo_y_sustituye_por_id() = runTest {
        val repo = repo(testScheduler)
        repo.save(trip("viejo", endedAtMs = 1_000L))
        repo.save(trip("nuevo", endedAtMs = 5_000L, mode = TravelMode.BICI))
        repo.save(trip("medio", endedAtMs = 3_000L, mode = TravelMode.COCHE))
        // La altimetría llega después: mismo id, se sustituye sin duplicar.
        repo.save(trip("viejo", endedAtMs = 1_000L, withElevation = true))

        val trips = repo(testScheduler).trips().first()

        assertEquals(listOf("nuevo", "medio", "viejo"), trips.map { it.id })
        assertEquals(elevation, trips.last().elevation)
        assertEquals(listOf(TravelMode.BICI, TravelMode.COCHE, TravelMode.PIE), trips.map { it.mode })
    }

    @Test
    fun borra_un_viaje() = runTest {
        val repo = repo(testScheduler)
        repo.save(trip("a", endedAtMs = 1_000L))
        repo.save(trip("b", endedAtMs = 2_000L))

        repo.delete("a")

        assertNull(repo(testScheduler).get("a"))
        assertEquals(listOf("b"), repo.trips().first().map { it.id })
    }

    @Test
    fun sin_fichero_esta_vacio_y_un_fichero_roto_se_aparta_sin_perderlo() = runTest {
        assertEquals(emptyList(), repo(testScheduler).trips().first())

        file.parentFile.mkdirs()
        file.writeText("{ esto no es json")
        val repo = repo(testScheduler)

        assertEquals(emptyList(), repo.trips().first())
        assertTrue(file.parentFile.listFiles()!!.any { it.name.startsWith("history.json.corrupto-") })
        repo.save(trip("a", endedAtMs = 1_000L))
        assertEquals(listOf("a"), repo(testScheduler).trips().first().map { it.id })
    }

    // F8a (D-47): el JSON de D-41, escrito antes de que `SavedTrip` ganara `savedName`, no tiene ese campo.
    @Test
    fun un_json_antiguo_sin_savedName_se_lee_con_savedName_nulo() = runTest {
        file.parentFile.mkdirs()
        file.writeText(
            """
            {"version":1,"trips":[{"id":"viejo","mode":"PIE","startedAtMs":100,"endedAtMs":6300,
            "arrived":true,"destinationName":"Playa de los Muertos","track":"","distanceM":8100.0,
            "movingTimeS":5820.0,"elapsedS":6200.0,"avgSpeedKmh":5.01,"maxSpeedKmh":7.3}]}
            """.trimIndent(),
        )

        val trip = repo(testScheduler).get("viejo")

        assertEquals(null, trip?.savedName)
        assertEquals("Playa de los Muertos", trip?.destinationName)
    }

    @Test
    fun guarda_y_recupera_savedName_ruta_guardada() = runTest {
        val repo = repo(testScheduler)
        repo.save(trip("a", endedAtMs = 1_000L))

        repo.save(repo.get("a")!!.copy(savedName = "Vuelta a la playa"))

        assertEquals("Vuelta a la playa", repo(testScheduler).get("a")?.savedName)
    }
}
