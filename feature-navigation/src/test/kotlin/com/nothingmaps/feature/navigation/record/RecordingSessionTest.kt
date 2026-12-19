package com.nothingmaps.feature.navigation.record

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.domain.navigation.TraceSimulator
import com.nothingmaps.core.domain.trips.track
import com.nothingmaps.core.model.ElevationProfile
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.SavedTrip
import com.nothingmaps.core.model.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/**
 * Grabación libre con [TraceSimulator]: tiempo sin pausas con el reloj de pared, distancia sin lo andado en pausa,
 * servicio arriba y abajo, guardado en el historial con la traza completa y una sola grabación a la vez.
 */
class RecordingSessionTest {

    private val start = LatLng(37.15, -1.89)
    private val straight = RouteGeometry(listOf(start, LatLng(37.15 + 1_000.0 / 111_195.0, -1.89)))

    private var now = 1_000_000L
    private val launcher = object : RecordingServiceLauncher {
        var running = false
        var starts = 0
        override fun start() {
            running = true
            starts++
        }
        override fun stop() {
            running = false
        }
    }
    private val archived = mutableListOf<Triple<SavedTrip, List<LatLng>, Boolean>>()
    private val elevation = CompletableDeferred<ElevationProfile?>()
    private val session = RecordingSession(
        launcher = launcher,
        archive = { trip, track, withElevation ->
            archived += Triple(trip, track, withElevation)
            elevation
        },
        clock = { now },
        newId = { "grabacion-1" },
    )

    @Test
    fun graba_en_bici_con_pausa_y_guarda_el_recorrido_completo() {
        val sim = TraceSimulator(straight)
        assertTrue(session.start(TravelMode.BICI))
        assertTrue(launcher.running)

        // 0..500 m en 100 s; pausa 60 s (sigue moviéndose 250 m que no cuentan); 750..1000 m en 50 s.
        sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 500.0, startTimeMs = now).forEach { fix ->
            session.onFix(fix)
        }
        now += 100_000
        assertEquals("GRABANDO", session.state.value.status.name)
        assertEquals(100_000L, session.state.value.activeMs(now))
        assertEquals(18, session.state.value.speedKmh)

        session.pause()
        assertEquals(RecordingStatus.PAUSADA, session.state.value.status)
        sim.fixes(speedMps = 5.0, fromM = 500.0, toM = 750.0, startTimeMs = now + 1_000).forEach(session::onFix)
        now += 60_000
        assertEquals(100_000L, session.state.value.activeMs(now))       // el cronómetro no corre en pausa
        assertEquals(500.0, session.state.value.distanceM, 3.0)

        session.resume()
        sim.fixes(speedMps = 5.0, fromM = 750.0, toM = 1_000.0, startTimeMs = now + 1_000).forEach(session::onFix)
        now += 51_000
        assertEquals(151_000L, session.state.value.activeMs(now))
        assertTrue(session.state.value.liveTrack.size > 100)

        val finished = session.finish()!!

        assertFalse(session.state.value.active)
        assertFalse(launcher.running)
        assertEquals(TravelMode.BICI, finished.mode)
        assertEquals(151.0, finished.activeS, 0.001)
        assertEquals(750.0, finished.summary.distanceM, 3.0)
        assertSame(finished, session.finished.value)
        // Guardado: sin destino («Ruta terminada»), fechas de la grabación, traza entera y altimetría pedida.
        val (trip, track, withElevation) = archived.single()
        assertEquals("grabacion-1", trip.id)
        assertFalse(trip.arrived)
        assertNull(trip.destinationName)
        assertEquals(1_000_000L, trip.startedAtMs)
        assertEquals(now, trip.endedAtMs)
        assertEquals(151.0, trip.elapsedS, 0.001)
        assertEquals(finished.summary.track.size, trip.track.size)
        assertSame(finished.summary.track, track)
        assertTrue(withElevation)
        assertNotNull(finished.elevation)
    }

    @Test
    fun una_sola_grabacion_a_la_vez_y_sin_traza_no_se_guarda() {
        assertTrue(session.start(TravelMode.PIE))
        assertFalse(session.start(TravelMode.BICI))
        assertEquals(TravelMode.PIE, session.state.value.mode)
        assertEquals(1, launcher.starts)

        now += 5_000
        val finished = session.finish()!!           // sin fixes

        assertNull(finished.trip)
        assertNull(finished.elevation)
        assertTrue(archived.isEmpty())
        assertSame(finished, session.finish())      // terminar otra vez no hace nada nuevo
        session.clearFinished()
        assertNull(session.finished.value)
    }

    @Test
    fun los_fixes_en_pausa_mueven_el_puck_pero_no_la_traza() {
        session.start(TravelMode.PIE)
        val sim = TraceSimulator(straight)
        sim.fixes(speedMps = 1.4, fromM = 0.0, toM = 100.0, startTimeMs = now).forEach(session::onFix)
        session.pause()
        val trackAtPause = session.state.value.liveTrack
        val later = sim.fixAt(300.0, speedMps = 1.4, timeMs = now + 200_000)

        session.onFix(later)

        assertEquals(later, session.state.value.lastFix)
        assertEquals(trackAtPause, session.state.value.liveTrack)
    }

    @Test
    fun al_terminar_quien_ve_la_sesion_inactiva_ya_tiene_el_resumen() = runTest {
        // Revisión, punto 1: la pantalla salía sin «Ruta terminada» porque veía «inactiva» antes que el resumen.
        session.start(TravelMode.BICI)
        TraceSimulator(straight).fixes(speedMps = 5.0, fromM = 0.0, toM = 300.0, startTimeMs = now).forEach(session::onFix)
        val seenWhenInactive = mutableListOf<FinishedRecording?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            session.state.collect { if (!it.active) seenWhenInactive += session.finished.value }
        }

        val finished = session.finish()

        assertNotNull(finished)
        assertSame(finished, seenWhenInactive.single())
    }

    @Test
    fun una_grabacion_interrumpida_se_recupera_de_disco_y_sigue_sumando() {
        val dir = Files.createTempDirectory("grabacion").toFile()
        try {
            val file = File(dir, "recording/checkpoint.json")
            val sim = TraceSimulator(straight)
            val first = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "a" })
            first.start(TravelMode.PIE)
            // 400 m en 80 s; el guardado cada 30 s deja en disco lo hecho hasta el último fix con checkpoint.
            sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 400.0, startTimeMs = now).forEach { fix ->
                now = 1_000_000L + fix.timeMs - 1_000_000L
                first.onFix(fix)
            }
            assertTrue(file.exists())
            // El proceso muere: otra sesión (otro proceso) lee el disco.
            val second = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "b" })
            val saved = second.recoverable.value!!
            assertEquals(TravelMode.PIE, saved.mode)
            assertTrue(saved.distanceM in 200.0..400.0, "${saved.distanceM}")

            now += 120_000
            assertTrue(second.recover())
            assertEquals(RecordingStatus.GRABANDO, second.state.value.status)
            assertEquals(saved.activeMs, second.state.value.activeMs(now))
            assertNull(second.recoverable.value)
            // Sigue desde 600 m (lo andado mientras la app estaba muerta no cuenta).
            sim.fixes(speedMps = 5.0, fromM = 600.0, toM = 1_000.0, startTimeMs = now + 1_000).forEach(second::onFix)
            val finished = second.finish()!!
            assertEquals(saved.distanceM + 400.0, finished.summary.distanceM, 5.0)
            assertFalse(file.exists())                    // terminada: nada que recuperar
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun una_grabacion_interrumpida_se_puede_terminar_sin_seguir_o_descartar() {
        val dir = Files.createTempDirectory("grabacion").toFile()
        try {
            val file = File(dir, "checkpoint.json")
            val first = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "a" })
            first.start(TravelMode.BICI)
            TraceSimulator(straight).fixes(speedMps = 5.0, fromM = 0.0, toM = 400.0, startTimeMs = now).forEach(first::onFix)
            first.pause()                                 // la pausa también guarda

            val second = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "b" })
            assertTrue(second.recoverable.value!!.paused)
            val startsBefore = launcher.starts
            val finished = second.finishRecovered()!!
            assertEquals(400.0, finished.summary.distanceM, 3.0)
            assertEquals("b", finished.trip!!.id)
            assertEquals(startsBefore, launcher.starts)   // terminar no levanta el servicio
            assertSame(finished, second.finished.value)
            assertFalse(file.exists())

            val third = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "c" })
            assertNull(third.recoverable.value)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun descartar_borra_la_grabacion_interrumpida() {
        val dir = Files.createTempDirectory("grabacion").toFile()
        try {
            val file = File(dir, "checkpoint.json")
            val first = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "a" })
            first.start(TravelMode.BICI)
            val second = RecordingSession(launcher, { _, _, _ -> null }, { now }, RecordingCheckpointStore(file), { "b" })
            assertNotNull(second.recoverable.value)
            second.discardRecovered()
            assertNull(second.recoverable.value)
            assertFalse(file.exists())
            assertFalse(second.recover())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun la_velocidad_del_mini_velocimetro_caduca_sin_fixes() {
        session.start(TravelMode.BICI)
        TraceSimulator(straight).fixes(speedMps = 5.0, fromM = 0.0, toM = 50.0, startTimeMs = now).forEach(session::onFix)
        assertEquals(18, session.speedAt(now + 2_000))
        assertNull(session.speedAt(now + 4_000))
    }

    @Test
    fun la_traza_en_vivo_se_reduce_si_es_muy_larga_pero_conserva_el_final_entero() {
        val long = List(10_000) { i -> LatLng(37.0 + i * 1e-5, -1.0) }
        val live = liveTrackOf(long)
        assertEquals(LIVE_TRACK_MAX_POINTS, live.size)
        assertEquals(long.first(), live.first())
        assertEquals(long.takeLast(1_000), live.takeLast(1_000))
        val short = long.take(500)
        assertSame(short, liveTrackOf(short))
    }
}
