package com.nothingmaps.feature.saved.data

import androidx.room.withTransaction
import com.nothingmaps.core.domain.trips.JsonFileTripHistoryRepository
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Migra el historial de viajes del JSON de D-41 a Room, sin perder ninguno (D-43). Se llama la primera vez que se
 * usa [RoomTripHistoryRepository] (no al arrancar la app).
 *
 * 1. Si `meta.json_trips_migrated` existe → nada.
 * 2. Si no existe el fichero → se marca migrado (no hay nada que traer) y se sale.
 * 3. Se lee con [JsonFileTripHistoryRepository] (mismo código de D-41: un fichero roto se aparta solo).
 * 4. En una transacción: `INSERT OR IGNORE` de todos los viajes por id (si ya hay uno en Room, gana Room),
 *    se comprueba que todos los ids del JSON están en Room, y se escribe la marca de migrado.
 * 5. Tras el `commit`: se renombra el fichero a `history.json.migrado-<ms>` (nunca se borra).
 * 6. Si algo falla en la transacción: rollback (nada se escribe, ni la marca), el JSON queda intacto y no se
 *    renombra; [RoomTripHistoryRepository] sigue devolviendo Room ∪ JSON hasta el siguiente intento.
 */
class JsonTripsMigrator @Inject constructor(
    private val db: NothingDatabase,
    private val tripsDao: TripsDao,
    private val metaDao: MetaDao,
    private val historyFile: File,
) {
    /** true si la marca de migrado ya está puesta (commit con éxito): [RoomTripHistoryRepository] la usa para
     *  saber si todavía tiene que reflejar los borrados también en el JSON antiguo. */
    suspend fun isMigrated(): Boolean = metaDao.get(META_MIGRATED_KEY) != null

    suspend fun migrateIfNeeded() {
        if (metaDao.get(META_MIGRATED_KEY) != null) return

        if (!historyFile.exists()) {
            metaDao.set(MetaEntity(META_MIGRATED_KEY, System.currentTimeMillis().toString()))
            return
        }

        val fileTrips = JsonFileTripHistoryRepository(historyFile).trips().first()
        if (fileTrips.isEmpty()) {
            metaDao.set(MetaEntity(META_MIGRATED_KEY, System.currentTimeMillis().toString()))
            return
        }

        db.withTransaction {
            tripsDao.insertIgnoring(fileTrips.map { it.toEntity() })
            val roomIds = tripsDao.allIds().toSet()
            val missing = fileTrips.map { it.id } - roomIds
            check(missing.isEmpty()) { "Migración incompleta, faltan en Room: $missing" }
            metaDao.set(MetaEntity(META_MIGRATED_KEY, System.currentTimeMillis().toString()))
        }

        // Fuera de la transacción, solo si el commit anterior tuvo éxito: no se borra, queda de copia.
        val renamed = File(historyFile.parentFile, "${historyFile.name}.migrado-${System.currentTimeMillis()}")
        historyFile.renameTo(renamed)
    }

    companion object {
        const val META_MIGRATED_KEY = "json_trips_migrated"
    }
}
