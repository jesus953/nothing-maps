package com.nothingmaps.feature.saved.data

import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.MarkerIcon
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomUserMarkersRepositoryTest {

    private lateinit var db: NothingDatabase
    private lateinit var repo: RoomUserMarkersRepository

    @BeforeTest
    fun setUp() {
        db = NothingDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        repo = RoomUserMarkersRepository(db.markersDao())
    }

    @AfterTest
    fun tearDown() = db.close()

    @Test
    fun añade_y_persiste_un_marcador() = runTest {
        val marker = repo.add(LatLng(37.1524, -1.8945), MarkerIcon.CORAZON, "Casa de Juan", "Calle Mayor, 1")

        assertEquals(1, repo.markers().first().size)
        assertEquals(marker, repo.get(marker.id))
        assertEquals(MarkerIcon.CORAZON, repo.get(marker.id)?.icon)
    }

    @Test
    fun update_cambia_icono_y_nombre() = runTest {
        val marker = repo.add(LatLng(0.0, 0.0), MarkerIcon.PUNTO, null, null)

        repo.update(marker.id, MarkerIcon.BARCO, "Muelle")

        val updated = repo.get(marker.id)!!
        assertEquals(MarkerIcon.BARCO, updated.icon)
        assertEquals("Muelle", updated.name)
        assertEquals(marker.createdAtMs, updated.createdAtMs)
    }

    @Test
    fun delete_y_restore_dejan_el_marcador_identico() = runTest {
        val marker = repo.add(LatLng(37.0, -1.0), MarkerIcon.CUMBRE, "Pico", "Sierra")

        val deleted = repo.delete(marker.id)
        assertEquals(marker, deleted)
        assertEquals(0, repo.markers().first().size)

        repo.restore(deleted!!)

        assertEquals(marker, repo.get(marker.id))
        assertEquals(1, repo.markers().first().size)
    }

    @Test
    fun delete_de_un_id_inexistente_no_falla() = runTest {
        assertNull(repo.delete("no-existe"))
    }

    @Test
    fun search_sin_tildes_por_nombre_y_direccion() = runTest {
        repo.add(LatLng(37.0, -1.0), MarkerIcon.FUENTE, "Fuente morisca", "Olmar")
        repo.add(LatLng(37.1, -1.1), MarkerIcon.BARCO, "Muelle", "Garrucha")

        val porNombre = repo.search("fuente").first()
        val porDireccion = repo.search("garrucha").first()

        assertEquals(listOf("Fuente morisca"), porNombre.map { it.name })
        assertEquals(listOf("Muelle"), porDireccion.map { it.name })
    }
}
