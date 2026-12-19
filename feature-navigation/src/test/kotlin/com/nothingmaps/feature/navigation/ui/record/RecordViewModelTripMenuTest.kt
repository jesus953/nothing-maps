package com.nothingmaps.feature.navigation.ui.record

import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.ElevationSample
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import com.nothingmaps.core.model.TripHistoryRepository
import com.nothingmaps.feature.navigation.record.RecordingServiceLauncher
import com.nothingmaps.feature.navigation.record.RecordingSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before

/**
 * G.6 (opción A): pulsación larga en un recorrido de la pestaña «Rutas» → ponerle nombre (sale en Guardados sin
 * duplicarse), quitarlo de guardadas y borrarlo con «DESHACER» 5 s.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RecordViewModelTripMenuTest {

    private val elevation = ElevationProfile(listOf(ElevationSample(0.0, 10.0), ElevationSample(20.0, 14.0)), 10.0, 14.0, 4.0, 0.0, 20.0)
    private val bike = trip("bici", TravelMode.BICI, endedAtMs = 2_000_000, destinationName = null, elevation = elevation)
    private val car = trip("coche", TravelMode.COCHE, endedAtMs = 1_000_000, destinationName = "Montíba")

    private val history = FakeTripHistory(listOf(bike, car))

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): RecordViewModel {
        val vm = RecordViewModel(
            session = RecordingSession(launcher = NoopLauncher, archive = { _, _, _ -> null }, clock = { 0L }),
            history = history,
            navigation = IdleNavigation,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        runCurrent()
        return vm
    }

    private fun RecordViewModel.row(id: String) = state.value.trips.first { it.id == id }

    @Test
    fun ponerle_nombre_lo_guarda_en_el_mismo_viaje_sin_duplicarlo_y_la_lista_ensena_el_nombre() = runTest {
        val vm = viewModel()
        assertEquals("Ruta en bici", vm.row("bici").title)
        assertFalse(vm.row("bici").saved)

        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        assertEquals("bici", vm.state.value.tripMenu?.row?.id)

        vm.onEvent(RecordEvent.NameClicked)
        runCurrent()
        assertNull(vm.state.value.tripMenu)                                  // la hoja se cierra al abrir el diálogo
        assertEquals(TripNameDialogUi("bici", initialName = "Ruta en bici", renaming = false), vm.state.value.nameDialog)

        vm.onEvent(RecordEvent.NameConfirmed("  Vuelta   a la playa "))
        runCurrent()
        assertNull(vm.state.value.nameDialog)
        assertEquals(2, history.all().size)                                  // mismo id: sustituido, no duplicado
        val saved = history.all().first { it.id == "bici" }
        assertEquals("Vuelta a la playa", saved.savedName)
        assertEquals(bike.copy(savedName = "Vuelta a la playa"), saved)      // traza y altimetría intactas
        assertEquals("Vuelta a la playa", vm.row("bici").title)              // el nombre en lugar del lugar
        assertTrue(vm.row("bici").saved)
    }

    @Test
    fun con_nombre_se_puede_cambiar_y_quitar_de_guardadas_sin_borrar_el_viaje() = runTest {
        history.save(car.copy(savedName = "Al trabajo"))
        val vm = viewModel()
        assertEquals("Al trabajo", vm.row("coche").title)

        vm.onEvent(RecordEvent.TripLongPressed("coche"))
        assertTrue(vm.state.value.tripMenu!!.row.saved)                      // la hoja ofrece «Quitar de guardadas»
        vm.onEvent(RecordEvent.NameClicked)
        runCurrent()
        assertEquals(TripNameDialogUi("coche", initialName = "Al trabajo", renaming = true), vm.state.value.nameDialog)
        vm.onEvent(RecordEvent.NameConfirmed("Oficina"))
        runCurrent()
        assertEquals("Oficina", history.all().first { it.id == "coche" }.savedName)

        vm.onEvent(RecordEvent.TripLongPressed("coche"))
        vm.onEvent(RecordEvent.UnsaveClicked)
        runCurrent()
        assertNull(vm.state.value.tripMenu)
        assertEquals(2, history.all().size)                                  // sigue en el historial
        assertNull(history.all().first { it.id == "coche" }.savedName)
        assertEquals("Montíba", vm.row("coche").title)                       // vuelve al lugar
        assertFalse(vm.row("coche").saved)
    }

    @Test
    fun un_nombre_vacio_no_guarda_y_el_dialogo_sigue_abierto() = runTest {
        val vm = viewModel()
        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        vm.onEvent(RecordEvent.NameClicked)
        runCurrent()
        val saves = history.saves

        vm.onEvent(RecordEvent.NameConfirmed("   "))
        runCurrent()
        assertNotNull(vm.state.value.nameDialog)
        assertEquals(saves, history.saves)

        vm.onEvent(RecordEvent.NameDialogDismissed)
        assertNull(vm.state.value.nameDialog)
        assertNull(history.all().first { it.id == "bici" }.savedName)
    }

    @Test
    fun borrar_quita_la_fila_y_deshacer_la_devuelve_entera() = runTest {
        history.save(bike.copy(savedName = "Vuelta a la playa"))
        val vm = viewModel()

        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        vm.onEvent(RecordEvent.DeleteClicked)
        runCurrent()
        assertNull(vm.state.value.tripMenu)
        assertEquals(listOf("coche"), vm.state.value.trips.map { it.id })
        assertEquals(RecordViewModel.TRIP_DELETED_MESSAGE, vm.state.value.undo?.message)
        assertEquals("DESHACER", vm.state.value.undo?.actionLabel)

        advanceTimeBy(4_000)
        vm.onEvent(RecordEvent.UndoClicked)
        runCurrent()
        assertNull(vm.state.value.undo)
        assertEquals(bike.copy(savedName = "Vuelta a la playa"), history.all().first { it.id == "bici" })   // nombre, traza y altimetría
        assertEquals(listOf("bici", "coche"), vm.state.value.trips.map { it.id })

        advanceTimeBy(10_000)                                               // el temporizador cancelado no hace nada
        assertEquals(2, history.all().size)
    }

    @Test
    fun a_los_5_s_la_pildora_se_va_y_el_borrado_queda() = runTest {
        val vm = viewModel()
        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        vm.onEvent(RecordEvent.DeleteClicked)
        runCurrent()

        advanceTimeBy(RecordViewModel.UNDO_TIMEOUT_MS - 1)
        assertNotNull(vm.state.value.undo)
        advanceTimeBy(2)
        assertNull(vm.state.value.undo)

        vm.onEvent(RecordEvent.UndoClicked)                                 // tarde: ya no deshace
        runCurrent()
        assertEquals(listOf("coche"), history.all().map { it.id })
    }

    @Test
    fun un_segundo_borrado_deja_el_primero_borrado_y_deshacer_solo_devuelve_el_ultimo() = runTest {
        val vm = viewModel()
        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        vm.onEvent(RecordEvent.DeleteClicked)
        runCurrent()
        vm.onEvent(RecordEvent.TripLongPressed("coche"))
        vm.onEvent(RecordEvent.DeleteClicked)
        runCurrent()
        assertTrue(history.all().isEmpty())

        vm.onEvent(RecordEvent.UndoClicked)
        runCurrent()
        assertEquals(listOf("coche"), history.all().map { it.id })
    }

    @Test
    fun la_hoja_se_cierra_si_el_viaje_desaparece_y_no_se_abre_para_un_id_que_no_esta() = runTest {
        val vm = viewModel()
        vm.onEvent(RecordEvent.TripLongPressed("nada"))
        assertNull(vm.state.value.tripMenu)

        vm.onEvent(RecordEvent.TripLongPressed("coche"))
        assertNotNull(vm.state.value.tripMenu)
        history.delete("coche")                                              // p. ej. borrado desde Guardados
        runCurrent()
        assertNull(vm.state.value.tripMenu)

        vm.onEvent(RecordEvent.TripLongPressed("bici"))
        vm.onEvent(RecordEvent.TripMenuDismissed)
        assertNull(vm.state.value.tripMenu)
    }

    @Test
    fun el_nombre_se_limpia_y_se_corta_a_40_caracteres() {
        assertEquals("Vuelta a la playa", cleanTripName("\tVuelta  a\nla playa  "))
        assertEquals("", cleanTripName("   "))
        assertEquals(MAX_TRIP_NAME_LENGTH, cleanTripName("x".repeat(80)).length)
    }

    private fun trip(id: String, mode: TravelMode, endedAtMs: Long, destinationName: String?, elevation: ElevationProfile? = null) = SavedTrip(
        id = id,
        mode = mode,
        startedAtMs = endedAtMs - 600_000,
        endedAtMs = endedAtMs,
        arrived = destinationName != null,
        destinationName = destinationName,
        trackPolyline6 = "_p~iF~ps|U_ulLnnqC",
        distanceM = 3_200.0,
        movingTimeS = 540.0,
        elapsedS = 600.0,
        avgSpeedKmh = 21.3,
        maxSpeedKmh = 34.0,
        elevation = elevation,
    )
}

/** Historial en memoria con el contrato del real: `save` inserta o sustituye por id, del más reciente al más antiguo. */
private class FakeTripHistory(initial: List<SavedTrip>) : TripHistoryRepository {
    private val flow = MutableStateFlow(initial.sortedByDescending { it.endedAtMs })
    var saves = 0
        private set

    fun all(): List<SavedTrip> = flow.value

    override fun trips(): Flow<List<SavedTrip>> = flow

    override suspend fun get(id: String): SavedTrip? = flow.value.firstOrNull { it.id == id }

    override suspend fun save(trip: SavedTrip) {
        saves++
        flow.value = (flow.value.filterNot { it.id == trip.id } + trip).sortedByDescending { it.endedAtMs }
    }

    override suspend fun delete(id: String) {
        flow.value = flow.value.filterNot { it.id == id }
    }
}

private object NoopLauncher : RecordingServiceLauncher {
    override fun start() = Unit
    override fun stop() = Unit
}

private object IdleNavigation : NavigationSessionController {
    override val isActive: StateFlow<Boolean> = MutableStateFlow(false)
    override fun start(route: Route) = Unit
    override fun stop() = Unit
}
