package com.nothingmaps.feature.settings.settings

import app.cash.turbine.test
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontImportError
import com.nothingmaps.core.model.FontImportResult
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.RouteOptions
import com.nothingmaps.core.model.Units
import com.nothingmaps.core.model.UserFontsRepository
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

private class FakeAppPreferences(openSheet: Boolean = true) : AppPreferences {
    val open = MutableStateFlow(openSheet)
    val paths: Map<FontRole, MutableStateFlow<String?>> = FontRole.entries.associateWith { MutableStateFlow<String?>(null) }
    override val routeOptions: Flow<RouteOptions> = flowOf(RouteOptions())
    override val units: Flow<Units> = flowOf(Units.KM)
    override val houseNumbers: Flow<Boolean> = flowOf(true)
    override val openPlaceSheet: Flow<Boolean> = open
    override suspend fun setOpenPlaceSheet(enabled: Boolean) { open.value = enabled }
    val businesses = MutableStateFlow(true)
    override val showBusinesses: Flow<Boolean> = businesses
    override suspend fun setShowBusinesses(enabled: Boolean) { businesses.value = enabled }
    override fun fontPath(role: FontRole): Flow<String?> = paths.getValue(role)
    override suspend fun setFontPath(role: FontRole, path: String?) { paths.getValue(role).value = path }
}

/**
 * Copia el contrato real de `AndroidUserFontsRepository` (§ import válido → persiste en
 * [prefs]; import inválido → no toca lo que hubiera): así el VM se prueba contra el mismo
 * comportamiento que verá en producción, sin acoplarse a Android (`Typeface`, SAF).
 */
private class FakeUserFontsRepository(private val prefs: FakeAppPreferences) : UserFontsRepository {
    var nextResult: FontImportResult = FontImportResult.Ok("/fonts/ui.ttf")
    val importCalls = mutableListOf<Pair<FontRole, String>>()
    val resetCalls = mutableListOf<FontRole>()

    override fun fontPaths(): Flow<Map<FontRole, String?>> = combine(
        prefs.fontPath(FontRole.UI),
        prefs.fontPath(FontRole.MONO),
        prefs.fontPath(FontRole.DOT),
    ) { ui, mono, dot -> mapOf(FontRole.UI to ui, FontRole.MONO to mono, FontRole.DOT to dot) }

    override suspend fun importFont(role: FontRole, sourceUri: String): FontImportResult {
        importCalls += role to sourceUri
        val result = nextResult
        if (result is FontImportResult.Ok) prefs.setFontPath(role, result.path)
        return result
    }

    override suspend fun reset(role: FontRole) {
        resetCalls += role
        prefs.setFontPath(role, null)
    }
}

/**
 * `SettingsViewModel` (G.17 + D-46): el estado solo puede venir de [AppPreferences]/
 * [UserFontsRepository], así que estos tests comprueban la traducción de sus flows a
 * [SettingsUiState] y que cada [SettingsEvent] llama al método correcto — nunca lógica de
 * fichero/red, que ya prueba `AndroidUserFontsRepository` en `:app` (fuera de este módulo).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel(prefs: FakeAppPreferences = FakeAppPreferences()): Pair<SettingsViewModel, FakeUserFontsRepository> {
        val fonts = FakeUserFontsRepository(prefs)
        return SettingsViewModel(prefs, fonts) to fonts
    }

    @Test
    fun estado_inicial_lee_openPlaceSheet_y_fuentes_de_AppPreferences() = runTest(dispatcher) {
        val prefs = FakeAppPreferences(openSheet = false)
        prefs.paths.getValue(FontRole.UI).value = "/fonts/ui.ttf"
        val (vm, _) = viewModel(prefs)

        vm.state.test {
            val state = awaitItem()
            assertFalse(state.loading)
            assertFalse(state.openPlaceSheet)
            assertTrue(state.fonts.getValue(FontRole.UI).isCustom)
            assertEquals("ui.ttf", state.fonts.getValue(FontRole.UI).fileName)
            assertFalse(state.fonts.getValue(FontRole.MONO).isCustom)
            assertNull(state.fonts.getValue(FontRole.MONO).fileName)
        }
    }

    @Test
    fun OpenPlaceSheetToggled_persiste_en_AppPreferences() = runTest(dispatcher) {
        val prefs = FakeAppPreferences(openSheet = true)
        val (vm, _) = viewModel(prefs)

        vm.state.test {
            awaitItem() // estado inicial
            vm.onEvent(SettingsEvent.OpenPlaceSheetToggled(false))
            assertFalse(awaitItem().openPlaceSheet)
            assertFalse(prefs.open.value)
        }
    }

    @Test
    fun showBusinesses_arranca_activado_y_ShowBusinessesToggled_lo_persiste() = runTest(dispatcher) {
        val prefs = FakeAppPreferences()
        val (vm, _) = viewModel(prefs)

        vm.state.test {
            assertTrue(awaitItem().showBusinesses)
            vm.onEvent(SettingsEvent.ShowBusinessesToggled(false))
            assertFalse(awaitItem().showBusinesses)
            assertFalse(prefs.businesses.value)
            vm.onEvent(SettingsEvent.ShowBusinessesToggled(true))
            assertTrue(awaitItem().showBusinesses)
        }
    }

    @Test
    fun FontPicked_ok_actualiza_la_fila_sin_aviso() = runTest(dispatcher) {
        val prefs = FakeAppPreferences()
        val (vm, fonts) = viewModel(prefs)
        fonts.nextResult = FontImportResult.Ok("/fonts/ui.ttf")

        vm.state.test {
            awaitItem()
            vm.onEvent(SettingsEvent.FontPicked(FontRole.UI, "content://picked"))
            val updated = awaitItem()
            assertTrue(updated.fonts.getValue(FontRole.UI).isCustom)
            assertFalse(updated.fonts.getValue(FontRole.UI).error)
        }
        assertEquals(listOf(FontRole.UI to "content://picked"), fonts.importCalls)
    }

    @Test
    fun FontPicked_invalido_marca_el_aviso_y_no_toca_lo_guardado() = runTest(dispatcher) {
        val prefs = FakeAppPreferences()
        prefs.paths.getValue(FontRole.MONO).value = "/fonts/mono.ttf" // ya había una fuente propia
        val (vm, fonts) = viewModel(prefs)
        fonts.nextResult = FontImportResult.Error(FontImportError.INVALIDA)

        vm.state.test {
            awaitItem()
            vm.onEvent(SettingsEvent.FontPicked(FontRole.MONO, "content://bad"))
            val updated = awaitItem()
            assertTrue(updated.fonts.getValue(FontRole.MONO).error)
            // El contrato de UserFontsRepository dice que un fallo no toca lo ya guardado.
            assertTrue(updated.fonts.getValue(FontRole.MONO).isCustom)
            assertEquals("mono.ttf", updated.fonts.getValue(FontRole.MONO).fileName)
        }
    }

    @Test
    fun FontReset_vuelve_a_la_fuente_de_fabrica() = runTest(dispatcher) {
        val prefs = FakeAppPreferences()
        prefs.paths.getValue(FontRole.DOT).value = "/fonts/dot.ttf"
        val (vm, fonts) = viewModel(prefs)

        vm.state.test {
            awaitItem()
            vm.onEvent(SettingsEvent.FontReset(FontRole.DOT))
            val updated = awaitItem()
            assertFalse(updated.fonts.getValue(FontRole.DOT).isCustom)
            assertNull(updated.fonts.getValue(FontRole.DOT).fileName)
        }
        assertEquals(listOf(FontRole.DOT), fonts.resetCalls)
    }

    @Test
    fun FontErrorDismissed_limpia_el_aviso_sin_tocar_la_ruta() = runTest(dispatcher) {
        val prefs = FakeAppPreferences()
        val (vm, fonts) = viewModel(prefs)
        fonts.nextResult = FontImportResult.Error(FontImportError.LECTURA)

        vm.state.test {
            awaitItem()
            vm.onEvent(SettingsEvent.FontPicked(FontRole.DOT, "content://unreadable"))
            assertTrue(awaitItem().fonts.getValue(FontRole.DOT).error)
            vm.onEvent(SettingsEvent.FontErrorDismissed(FontRole.DOT))
            assertFalse(awaitItem().fonts.getValue(FontRole.DOT).error)
        }
    }

    @Test
    fun Back_emite_Close() = runTest(dispatcher) {
        val (vm, _) = viewModel()
        vm.effects.test {
            vm.onEvent(SettingsEvent.Back)
            assertEquals(SettingsEffect.Close, awaitItem())
        }
    }
}
