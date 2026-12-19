package com.nothingmaps.feature.auto.navigation

import com.nothingmaps.core.domain.DistanceUnit
import com.nothingmaps.core.domain.DistanceValue
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.SpeedCameraKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `CarNavigationPresenter` y `CarNavUiMapper` (plan-auto.md §5.2): JVM puro, sin car-app. */
@OptIn(ExperimentalCoroutinesApi::class)
class CarNavigationPresenterTest {

    private val format = FormatUseCase()
    private val engine = FakeEngine()
    private val session = FakeSession(engine)
    private val radar = MutableStateFlow<RadarAlert?>(null)

    private fun TestScope.presenter(): Pair<CarNavigationPresenter, MutableList<CarNavEffect>> {
        val p = CarNavigationPresenter(engine.state, radar, session, backgroundScope, format, clock = { 500_000L })
        val effects = mutableListOf<CarNavEffect>()
        backgroundScope.launch { p.effects.collect { effects += it } }
        return p to effects
    }

    // ---- mapeo de la tarjeta ----

    @Test
    fun `tarjeta del boceto - 450 m A-334 y luego rotonda 2a salida`() {
        val ui = CarNavUiMapper.map(CarNavFixtures.navigating(150.0), null, format, 0L)
        assertFalse(ui.loading)
        assertEquals(ManeuverKind.DERECHA, ui.step?.kind)
        assertEquals("A-334", ui.step?.cue)
        assertEquals("A-334", ui.step?.road)
        assertEquals(DistanceValue(450.0, DistanceUnit.METROS), ui.distanceToManeuver)
        assertEquals("Rotonda, 2.ª salida", ui.next?.cue)
        assertEquals(2, ui.next?.exitNumber)
        assertEquals("Calle Mayor", ui.currentRoad)
        assertEquals("Suimasa", ui.destinationTitle)
        assertEquals(DistanceValue(1.8, DistanceUnit.KM_UN_DECIMAL), ui.remaining)
        assertEquals(1_000_000L, ui.etaEpochMs)
    }

    @Test
    fun `giros seguidos - al pasar una maniobra la tarjeta salta a la siguiente con la distancia nueva`() {
        val before = CarNavUiMapper.map(CarNavFixtures.navigating(1_490.0), null, format, 0L)
        val after = CarNavUiMapper.map(CarNavFixtures.navigating(1_505.0), null, format, 0L)
        assertEquals(ManeuverKind.ROTONDA, before.step?.kind)
        assertEquals(DistanceValue(10.0, DistanceUnit.METROS), before.distanceToManeuver)
        assertEquals(ManeuverKind.CAMBIO_SENTIDO, after.step?.kind)
        assertEquals(DistanceValue(300.0, DistanceUnit.METROS), after.distanceToManeuver)
        assertTrue(before.structureKey != after.structureKey, "cambio de maniobra: repintado inmediato")
    }

    @Test
    fun `vuelta en U sin nombre de via usa la instruccion y el luego es la llegada`() {
        val ui = CarNavUiMapper.map(CarNavFixtures.navigating(1_600.0), null, format, 0L)
        assertEquals(ManeuverKind.CAMBIO_SENTIDO, ui.step?.kind)
        assertEquals("Cambia de sentido", ui.step?.cue)
        assertNull(ui.step?.road)
        assertEquals(ManeuverKind.LLEGADA, ui.next?.kind)
        assertEquals("Destino · Suimasa", ui.next?.cue)
    }

    @Test
    fun `rotonda sin numero de salida dice solo Rotonda`() {
        assertEquals("Rotonda", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, null, "Avenida del Mar", "En la rotonda…"))
        assertEquals("Rotonda", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 0, null, "En la rotonda…"))
        assertEquals("Destino · Lidl", CarNavUiMapper.nextCue(ManeuverKind.LLEGADA, null, null, "Has llegado", "Lidl"))
        assertEquals("Destino", CarNavUiMapper.nextCue(ManeuverKind.LLEGADA, null, null, "Has llegado", null))
    }

    @Test
    fun `preparando sin primer fix va cargando y la llegada se estima con el reloj`() {
        val ui = CarNavUiMapper.map(CarNavFixtures.preparing(), null, format, 1_000L)
        assertTrue(ui.loading)
        assertNull(ui.step)
        assertEquals(1_000L + 190_000L, ui.etaEpochMs)
    }

    @Test
    fun `desvio - recalculando va cargando`() {
        val ui = CarNavUiMapper.map(CarNavFixtures.navigating(300.0, recalculating = true), null, format, 0L)
        assertTrue(ui.loading)
        assertTrue(ui.recalculating)
    }

    @Test
    fun `tunel - sin fixes el estado no cambia y la tarjeta tampoco`() {
        // El motor no emite sin fixes (D-12): la pantalla se queda con la última maniobra, sin cargar ni salir.
        val s = CarNavFixtures.navigating(700.0)
        assertEquals(CarNavUiMapper.map(s, null, format, 0L), CarNavUiMapper.map(s, null, format, 0L))
        assertFalse(CarNavUiMapper.map(s, null, format, 0L).loading)
    }

    // ---- radares (A1) ----

    @Test
    fun `radar fijo con la via donde esta`() {
        val ui = CarNavUiMapper.map(
            CarNavFixtures.navigating(150.0), RadarAlert(SpeedCameraKind.FIJO, 450.0, 80, overLimit = false), format, 0L,
        )
        assertEquals("Radar fijo · 80", ui.radar?.title)
        assertEquals("a 450 m · A-334", ui.radar?.subtitle)
    }

    @Test
    fun `tramo - media y limite, y lo que queda`() {
        val alert = RadarAlert(SpeedCameraKind.TRAMO, 2_100.0, 90, overLimit = false, inSection = true, sectionAverageKmh = 87)
        val ui = CarNavUiMapper.map(CarNavFixtures.navigating(700.0), alert, format, 0L)
        assertEquals("Tramo · media 87 / 90", ui.radar?.title)
        assertEquals("quedan 2,1 km · A-334", ui.radar?.subtitle)
        assertTrue(ui.radar!!.inSection)
    }

    @Test
    fun `semaforo y radar sin limite`() {
        val s = CarNavFixtures.navigating(150.0)
        assertEquals("Radar de semáforo", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.SEMAFORO, 300.0, null, false), s, format).title)
        assertEquals("Radar fijo", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.FIJO, 300.0, null, false), s, format).title)
        assertEquals("Tramo · 90", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.TRAMO, 300.0, 90, false), s, format).title)
    }

    // ---- presentador ----

    @Test
    fun `sigue al motor`() = runTest(UnconfinedTestDispatcher()) {
        engine.mutableState.value = CarNavFixtures.navigating(150.0)
        val (p, _) = presenter()
        assertEquals("A-334", p.state.value.step?.cue)
        engine.mutableState.value = CarNavFixtures.navigating(1_505.0)
        assertEquals(ManeuverKind.CAMBIO_SENTIDO, p.state.value.step?.kind)
        radar.value = RadarAlert(SpeedCameraKind.FIJO, 200.0, 50, overLimit = true)
        assertEquals("Radar fijo · 50", p.state.value.radar?.title)
    }

    @Test
    fun `llegada - se congela aunque el motor pare y Cerrar sale una vez sin volver a parar`() = runTest(UnconfinedTestDispatcher()) {
        engine.mutableState.value = CarNavFixtures.navigating(1_850.0)
        val (p, effects) = presenter()
        engine.mutableState.value = CarNavFixtures.arrived()
        engine.mutableState.value = NavigationState(phase = NavPhase.INACTIVA) // el finalizador para la sesión
        assertTrue(p.state.value.arrived)
        assertEquals("Suimasa", p.state.value.destinationTitle)
        assertNull(p.state.value.next)
        assertTrue(effects.isEmpty(), "la llegada espera a «Cerrar»")
        p.onEvent(CarNavEvent.CloseArrival)
        p.onEvent(CarNavEvent.CloseArrival)
        assertEquals(listOf<CarNavEffect>(CarNavEffect.Ended), effects)
        assertEquals(0, session.stops, "el motor ya estaba parado")
        assertTrue(p.isEnded)
    }

    @Test
    fun `parada desde el movil - el motor pasa a INACTIVA y la pantalla sale`() = runTest(UnconfinedTestDispatcher()) {
        engine.mutableState.value = CarNavFixtures.navigating(150.0)
        val (_, effects) = presenter()
        engine.stop()
        engine.stop()
        assertEquals(listOf<CarNavEffect>(CarNavEffect.Ended), effects)
    }

    @Test
    fun `Salir para la sesion una vez y sale una vez`() = runTest(UnconfinedTestDispatcher()) {
        engine.mutableState.value = CarNavFixtures.navigating(150.0)
        val (_, effects) = presenter().let { (p, e) -> p.onEvent(CarNavEvent.Stop); p to e }
        assertEquals(1, session.stops)
        assertEquals(listOf<CarNavEffect>(CarNavEffect.Ended), effects)
    }

    @Test
    fun `otra navegacion desde el movil con la llegada en pantalla la sustituye`() = runTest(UnconfinedTestDispatcher()) {
        engine.mutableState.value = CarNavFixtures.arrived()
        val (p, effects) = presenter()
        assertTrue(p.state.value.arrived)
        engine.mutableState.value = CarNavFixtures.navigating(10.0, route = CarNavFixtures.route("r2"))
        assertFalse(p.state.value.arrived)
        assertEquals("r2", p.state.value.route?.id)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun `sin radar al llegar`() {
        val ui = CarNavUiMapper.map(CarNavFixtures.arrived(), RadarAlert(SpeedCameraKind.FIJO, 10.0, 50, false), format, 0L)
        assertNull(ui.radar)
        assertFalse(ui.loading)
    }

    // ---- freno de repintado ----

    @Test
    fun `repintado - en el acto si cambia la maniobra, si no como mucho 1 por segundo`() {
        val gate = InvalidateGate()
        assertEquals(0, gate.delayFor("a", 0))
        gate.done("a", 0)
        assertEquals(1_000, gate.delayFor("a", 0))
        assertEquals(400, gate.delayFor("a", 600))
        assertEquals(0, gate.delayFor("a", 1_200))
        assertEquals(0, gate.delayFor("b", 100), "cambio de maniobra o de fase")
    }
}
