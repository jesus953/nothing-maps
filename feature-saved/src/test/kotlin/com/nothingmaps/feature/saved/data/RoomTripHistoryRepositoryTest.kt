package com.nothingmaps.feature.saved.data

import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.domain.navigation.TripSummary
import com.nothingmaps.core.domain.trips.JsonFileTripHistoryRepository
import com.nothingmaps.core.domain.trips.toSavedTrip
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sin JSON previo (base nueva, D-42): `RoomTripHistoryRepository` se comporta como `TripHistoryRepository` de siempre. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomTripHistoryRepositoryTest {

    private lateinit var dir: File
    private lateinit var db: NothingDatabase
    private lateinit var repo: RoomTripHistoryRepository

    private val summary = TripSummary(distanceM = 1000.0, movingTimeS = 600.0, elapsedS = 650.0, avgSpeedKmh = 6.0, maxSpeedKmh = 9.0, track = listOf(LatLng(37.0, -1.0)))

    private fun trip(id: String, endedAtMs: Long) = summary.toSavedTrip(id, TravelMode.PIE, endedAtMs, arrived = true, destinationName = "Nira")

    @BeforeTest
    fun setUp() {
        dir = java.nio.file.Files.createTempDirectory("trip-history-test").toFile()
        db = NothingDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        val historyFile = File(dir, "trips/history.json")   // no existe: base nueva
        val migrator = JsonTripsMigrator(db, db.tripsDao(), db.metaDao(), historyFile)
        repo = RoomTripHistoryRepository(db.tripsDao(), migrator, JsonFileTripHistoryRepository(historyFile))
    }

    @AfterTest
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    @Test
    fun guarda_y_lista_del_mas_reciente_al_mas_antiguo() = runTest {
        repo.save(trip("a", 1_000L))
        repo.save(trip("b", 3_000L))
        repo.save(trip("c", 2_000L))

        assertEquals(listOf("b", "c", "a"), repo.trips().first().map { it.id })
    }

    @Test
    fun save_sustituye_por_id_y_delete_borra() = runTest {
        repo.save(trip("a", 1_000L))
        repo.save(trip("a", 1_000L).copy(savedName = "Ruta guardada"))

        assertEquals("Ruta guardada", repo.get("a")?.savedName)
        assertEquals(1, repo.trips().first().size)

        repo.delete("a")

        assertNull(repo.get("a"))
        assertEquals(0, repo.trips().first().size)
    }

    /** Hallazgo del revisor: si la migración aún no terminó (p. ej. falló), `trips()`/`get()` leen Room ∪ JSON;
     *  borrar solo en Room hacía que el viaje "borrado" reapareciera desde el JSON antiguo en la siguiente lectura. */
    @Test
    fun borrar_sin_migrar_tambien_borra_del_json_antiguo() = runTest {
        val historyFile = File(dir, "trips/history-legacy.json")
        val legacyJsonRepo = JsonFileTripHistoryRepository(historyFile)
        legacyJsonRepo.save(trip("a", 1_000L))
        legacyJsonRepo.save(trip("b", 2_000L))

        // La migración falla (transacción simulada que revienta, como si_falla_la_transaccion de
        // JsonTripsMigratorTest): la marca no se pone y el JSON queda intacto, así que trips()/delete() siguen
        // consultando Room ∪ JSON.
        val failingDao = object : TripsDao by db.tripsDao() {
            override suspend fun insertIgnoring(trips: List<TripEntity>) = throw RuntimeException("fallo simulado")
        }
        val failingMigrator = JsonTripsMigrator(db, failingDao, db.metaDao(), historyFile)
        val neverMigratedRepo = RoomTripHistoryRepository(db.tripsDao(), failingMigrator, legacyJsonRepo)
        assertEquals(setOf("a", "b"), neverMigratedRepo.trips().first().map { it.id }.toSet())

        neverMigratedRepo.delete("a")

        assertEquals(setOf("b"), neverMigratedRepo.trips().first().map { it.id }.toSet())
        assertEquals(setOf("b"), legacyJsonRepo.trips().first().map { it.id }.toSet())
    }

    @Test
    fun borrar_ya_migrado_no_toca_el_json_renombrado() = runTest {
        val historyFile = File(dir, "trips/history-done.json")
        val legacyJsonRepo = JsonFileTripHistoryRepository(historyFile)
        val migrator = JsonTripsMigrator(db, db.tripsDao(), db.metaDao(), historyFile)
        migrator.migrateIfNeeded()   // sin fichero: se marca migrado sin más (JsonTripsMigratorTest)
        val migratedRepo = RoomTripHistoryRepository(db.tripsDao(), migrator, legacyJsonRepo)
        migratedRepo.save(trip("a", 1_000L))

        migratedRepo.delete("a")

        assertNull(migratedRepo.get("a"))
        assertTrue(!historyFile.exists(), "no debe recrear el JSON legado tras migrar")
    }
}
