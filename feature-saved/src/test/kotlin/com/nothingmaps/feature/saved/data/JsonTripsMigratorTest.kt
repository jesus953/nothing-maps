package com.nothingmaps.feature.saved.data

import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.domain.trips.JsonFileTripHistoryRepository
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Migración del historial JSON de D-41 a Room (D-43): sin perder viajes, renombrado tras el commit, sin duplicar
 *  en una segunda ejecución, y sin perder nada si la transacción falla. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JsonTripsMigratorTest {

    private lateinit var dir: File
    private lateinit var historyFile: File
    private lateinit var db: NothingDatabase

    @BeforeTest
    fun setUp() {
        dir = java.nio.file.Files.createTempDirectory("saved-trips-test").toFile()
        historyFile = File(dir, "trips/history.json")
        db = NothingDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
    }

    @AfterTest
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun copyFixture(name: String) {
        historyFile.parentFile!!.mkdirs()
        val text = checkNotNull(javaClass.classLoader?.getResourceAsStream("trips/$name")).bufferedReader().readText()
        historyFile.writeText(text)
    }

    private fun migrator(dao: TripsDao = db.tripsDao()) = JsonTripsMigrator(db, dao, db.metaDao(), historyFile)

    @Test
    fun migra_los_3_viajes_del_json_y_renombra_el_fichero() = runTest {
        copyFixture("history-3.json")
        val copy = File(dir, "trips/history-copy.json")
        copy.parentFile!!.mkdirs()
        copy.writeText(historyFile.readText())
        val expected = JsonFileTripHistoryRepository(copy).trips().first()

        migrator().migrateIfNeeded()

        val roomTrips = db.tripsDao().getAllOnce()
        assertEquals(3, roomTrips.size)
        val roomAsDomain = roomTrips.map { it.toDomain() }.sortedBy { it.id }
        assertEquals(expected.sortedBy { it.id }, roomAsDomain)

        assertTrue(!historyFile.exists())
        val renamed = dir.resolve("trips").listFiles()?.singleOrNull { it.name.startsWith("history.json.migrado-") }
        assertTrue(renamed != null && renamed.exists())
        assertTrue(db.metaDao().get(JsonTripsMigrator.META_MIGRATED_KEY) != null)
    }

    @Test
    fun segunda_ejecucion_no_duplica() = runTest {
        copyFixture("history-3.json")
        migrator().migrateIfNeeded()
        val afterFirst = db.tripsDao().getAllOnce().size

        // Segunda migración (por ejemplo, un nuevo proceso): la marca ya está puesta, no debe tocar nada más.
        migrator().migrateIfNeeded()

        assertEquals(afterFirst, db.tripsDao().getAllOnce().size)
        assertEquals(3, db.tripsDao().getAllOnce().size)
    }

    @Test
    fun un_fichero_roto_no_revienta_la_migracion() = runTest {
        copyFixture("history-roto.json")

        migrator().migrateIfNeeded()

        // JsonFileTripHistoryRepository aparta el roto solo; sin viajes que migrar, se marca migrado sin más.
        assertTrue(db.metaDao().get(JsonTripsMigrator.META_MIGRATED_KEY) != null)
        assertEquals(0, db.tripsDao().getAllOnce().size)
    }

    @Test
    fun sin_fichero_se_marca_migrado_sin_tocar_nada() = runTest {
        migrator().migrateIfNeeded()

        assertTrue(db.metaDao().get(JsonTripsMigrator.META_MIGRATED_KEY) != null)
        assertEquals(0, db.tripsDao().getAllOnce().size)
    }

    @Test
    fun si_falla_la_transaccion_el_json_queda_intacto_y_no_se_marca_migrado() = runTest {
        copyFixture("history-3.json")
        val failingDao = object : TripsDao by db.tripsDao() {
            override suspend fun insertIgnoring(trips: List<TripEntity>) {
                throw RuntimeException("fallo simulado en la transacción")
            }
        }

        // migrateIfNeeded relanza la excepción; quien la usa de verdad (RoomTripHistoryRepository) la atrapa.
        runCatching { migrator(failingDao).migrateIfNeeded() }

        assertTrue(historyFile.exists(), "el JSON debe seguir ahí si la migración falla")
        assertEquals(null, db.metaDao().get(JsonTripsMigrator.META_MIGRATED_KEY))
        assertEquals(0, db.tripsDao().getAllOnce().size)

        // RoomTripHistoryRepository, mientras tanto, sigue devolviendo Room ∪ JSON: los 3 viajes originales.
        val repo = RoomTripHistoryRepository(db.tripsDao(), migrator(failingDao), JsonFileTripHistoryRepository(historyFile))
        assertEquals(3, repo.trips().first().size)
    }
}
