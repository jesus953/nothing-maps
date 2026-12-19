package com.nothingmaps.app.di

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.nothingmaps.app.data.DataStoreAppPreferences
import com.nothingmaps.core.model.FontRole
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DataStoreAppPreferences] sobre DataStore Preferences (T8.4). Cada test apunta al mismo fichero en un directorio
 * temporal y abre instancias nuevas para simular "cerrar y volver a abrir la app": si una preferencia no sobrevive
 * a una instancia nueva sobre el mismo fichero, el bug del cliente (fuentes desaplicadas al reabrir) volvería. Cada
 * apertura cierra su propio [CoroutineScope] con `join()` (no solo `cancel()`) antes de abrir la siguiente
 * instancia: DataStore no permite dos instancias vivas a la vez sobre el mismo fichero.
 *
 * Con Robolectric (en vez de un test JVM puro): sin él, `Build.VERSION.SDK_INT` vale 0 en los tests y DataStore usa
 * el `File.renameTo()` de toda la vida (nada fiable en Windows para sobrescribir un fichero) en lugar del
 * `Files.move` atómico de `Api26Impl`, y las escrituras sobre un fichero ya existente fallan con
 * "Unable to rename ... This likely means that there are multiple instances of DataStore" aunque solo haya una.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreferencesModuleTest {

    private fun newTempDir(): File {
        val parent = File("build/tmp/prefs-test").apply { mkdirs() }
        return createTempDirectory(parent.toPath(), "app-prefs").toFile()
    }

    private fun openOn(dir: File): Pair<DataStoreAppPreferences, CoroutineScope> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(dir, "app_preferences.preferences_pb") }
        return DataStoreAppPreferences(store) to scope
    }

    private suspend fun CoroutineScope.closeAndAwait() {
        cancel()
        coroutineContext[Job]?.join()
    }

    @Test
    fun valores_por_defecto_igual_que_la_implementacion_en_memoria() = runBlocking {
        val dir = newTempDir()
        val (prefs, scope) = openOn(dir)

        assertTrue(prefs.openPlaceSheet.first())
        assertTrue(prefs.houseNumbers.first())
        assertTrue(prefs.showBusinesses.first())
        assertNull(prefs.fontPath(FontRole.UI).first())
        assertNull(prefs.fontPath(FontRole.MONO).first())
        assertNull(prefs.fontPath(FontRole.DOT).first())
        scope.closeAndAwait()
    }

    @Test
    fun openPlaceSheet_sobrevive_a_una_instancia_nueva_sobre_el_mismo_fichero() = runBlocking {
        val dir = newTempDir()
        val (first, firstScope) = openOn(dir)
        first.setOpenPlaceSheet(false)
        firstScope.closeAndAwait()

        val (second, secondScope) = openOn(dir)
        assertEquals(false, second.openPlaceSheet.first())
        secondScope.closeAndAwait()
    }

    @Test
    fun showBusinesses_por_defecto_activado_y_sobrevive_a_reabrir_apagado() = runBlocking {
        val dir = newTempDir()
        val (first, firstScope) = openOn(dir)
        assertTrue(first.showBusinesses.first())
        first.setShowBusinesses(false)
        firstScope.closeAndAwait()

        val (second, secondScope) = openOn(dir)
        assertEquals(false, second.showBusinesses.first())
        secondScope.closeAndAwait()
    }

    @Test
    fun fontPath_solo_cambia_el_rol_indicado_y_sobrevive_a_reabrir() = runBlocking {
        val dir = newTempDir()
        val fontFile = File(dir, "ui.ttf").apply { writeText("no importa el contenido") }

        val (first, firstScope) = openOn(dir)
        first.setFontPath(FontRole.UI, fontFile.absolutePath)
        firstScope.closeAndAwait()

        val (reopened, reopenedScope) = openOn(dir)
        assertEquals(fontFile.absolutePath, reopened.fontPath(FontRole.UI).first())
        assertNull(reopened.fontPath(FontRole.MONO).first())
        assertNull(reopened.fontPath(FontRole.DOT).first())
        reopenedScope.closeAndAwait()
    }

    @Test
    fun setFontPath_a_null_restablece_y_sobrevive_a_reabrir() = runBlocking {
        val dir = newTempDir()
        val fontFile = File(dir, "dot.otf").apply { writeText("no importa el contenido") }
        val (first, firstScope) = openOn(dir)
        first.setFontPath(FontRole.DOT, fontFile.absolutePath)
        firstScope.closeAndAwait()

        val (second, secondScope) = openOn(dir)
        second.setFontPath(FontRole.DOT, null)
        secondScope.closeAndAwait()

        val (third, thirdScope) = openOn(dir)
        assertNull(third.fontPath(FontRole.DOT).first())
        thirdScope.closeAndAwait()
    }

    @Test
    fun fontPath_devuelve_null_si_el_fichero_guardado_ya_no_existe() = runBlocking {
        val dir = newTempDir()
        val fontFile = File(dir, "mono.ttf").apply { writeText("no importa el contenido") }
        val (first, firstScope) = openOn(dir)
        first.setFontPath(FontRole.MONO, fontFile.absolutePath)
        firstScope.closeAndAwait()
        assertTrue(fontFile.delete())

        val (second, secondScope) = openOn(dir)
        assertNull(second.fontPath(FontRole.MONO).first())
        secondScope.closeAndAwait()
    }
}
