package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.domain.RouteGeometry
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.LocationFix
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `TripRecorder` con recorridos simulados: limpio, con ruido, con paradas, con huecos y con fixes basura. */
class TripRecorderTest {

    // Recta de ~1 km hacia el norte y una en L (500 m norte + 500 m este) para probar esquinas.
    private val start = LatLng(37.15, -1.89)
    private val straight = RouteGeometry(listOf(start, LatLng(37.15 + 1_000.0 / 111_195.0, -1.89)))
    private val corner = RouteGeometry(
        listOf(
            start,
            LatLng(37.15 + 500.0 / 111_195.0, -1.89),
            LatLng(37.15 + 500.0 / 111_195.0, -1.89 + 500.0 / (111_195.0 * Math.cos(Math.toRadians(37.15)))),
        ),
    )

    private fun record(fixes: List<LocationFix>): TripSummary = TripRecorder().apply { fixes.forEach(::add) }.summary()

    @Test
    fun traza_limpia_mide_la_distancia_el_tiempo_y_las_velocidades() {
        val summary = record(TraceSimulator(straight).fixes(speedMps = 5.0))

        assertEquals(covered(straight, 5.0), summary.distanceM, 0.5)
        assertEquals(199.0, summary.movingTimeS, 1.0)
        assertEquals(18.0, summary.avgSpeedKmh, 0.3)
        assertEquals(18.0, summary.maxSpeedKmh, 0.01)
        assertTrue(summary.track.size > 10)
    }

    @Test
    fun con_ruido_gaussiano_no_infla_la_distancia() {
        listOf(1L, 7L, 42L).forEach { seed ->
            val fixes = TraceSimulator(corner).fixes(speedMps = 5.0, seed = seed, noiseSigmaM = 3.0)
            val summary = record(fixes)
            assertEquals(covered(corner, 5.0), summary.distanceM, corner.lengthM * 0.05, "semilla $seed: ${summary.distanceM}")
        }
    }

    @Test
    fun a_pie_con_ruido_tambien_cuadra() {
        val fixes = TraceSimulator(straight).fixes(speedMps = 1.4, seed = 3L, noiseSigmaM = 2.5)
        val summary = record(fixes)
        assertEquals(covered(straight, 1.4), summary.distanceM, straight.lengthM * 0.06)
        assertEquals(5.04, summary.avgSpeedKmh, 0.4)
    }

    @Test
    fun una_parada_con_ruido_no_suma_distancia_ni_tiempo_en_movimiento() {
        val sim = TraceSimulator(straight)
        val random = Random(11L)
        val first = sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 500.0)                       // t = 0..100 s
        val stop = (1..120).map { i ->                                                      // 2 min parado
            val clean = sim.fixAt(500.0, speedMps = 0.0, timeMs = (100 + i) * 1_000L)
            clean.copy(
                position = LatLng(
                    clean.position.lat + random.nextGaussian() * 3.0 / 111_195.0,
                    clean.position.lon + random.nextGaussian() * 3.0 / 88_600.0,
                ),
                accuracyM = 8f,
                speedMps = 0f,
            )
        }
        val second = sim.fixes(speedMps = 5.0, fromM = 500.0, toM = straight.lengthM, startTimeMs = 221_000L)

        val summary = record(first + stop + second)

        assertEquals(covered(straight, 5.0), summary.distanceM, straight.lengthM * 0.02)
        assertEquals(200.0, summary.movingTimeS, 3.0)
        assertEquals(outOf(first + stop + second), summary.elapsedS, 0.001)
        assertEquals(18.0, summary.avgSpeedKmh, 0.5)
    }

    @Test
    fun un_hueco_de_gps_tunel_no_pierde_la_distancia() {
        val fixes = TraceSimulator(straight).fixes(speedMps = 12.5, gapFromS = 20, gapToS = 50)

        val summary = record(fixes)

        assertEquals(covered(straight, 12.5), summary.distanceM, 0.5)
        assertEquals(79.0, summary.movingTimeS, 1.0)   // ~1000 m a 12,5 m/s: el hueco se cuenta como movimiento
        assertEquals(45.0, summary.maxSpeedKmh, 0.01)
    }

    @Test
    fun ignora_fixes_imprecisos_y_saltos_imposibles() {
        val clean = TraceSimulator(straight).fixes(speedMps = 5.0)
        val dirty = clean.flatMapIndexed { i, fix ->
            when (i) {
                // Fix de antena (precisión 60 m) 200 m al este: fuera por precisión.
                50 -> listOf(fix, fix.copy(position = LatLng(fix.position.lat, fix.position.lon + 0.00225), accuracyM = 60f, timeMs = fix.timeMs + 500))
                // Fix "preciso" 5 km al norte medio segundo después: fuera por salto imposible.
                120 -> listOf(fix, fix.copy(position = LatLng(fix.position.lat + 0.045, fix.position.lon), timeMs = fix.timeMs + 500))
                else -> listOf(fix)
            }
        }

        val summary = record(dirty)

        assertEquals(covered(straight, 5.0), summary.distanceM, 0.5)
        assertEquals(18.0, summary.maxSpeedKmh, 0.01)
    }

    @Test
    fun sin_fixes_o_tras_reset_esta_vacio() {
        assertSame(TripSummary.EMPTY, TripRecorder().summary())
        val recorder = TripRecorder()
        TraceSimulator(straight).fixes(speedMps = 5.0).forEach(recorder::add)
        recorder.reset()
        assertSame(TripSummary.EMPTY, recorder.summary())
    }

    @Test
    fun simplificador_deja_como_mucho_max_puntos_y_conserva_los_extremos() {
        val points = List(5_001) { i -> LatLng(37.0 + i * 1e-5, -1.0) }
        val simplified = TraceSimplifier.simplify(points, 2_000)
        assertEquals(2_000, simplified.size)
        assertEquals(points.first(), simplified.first())
        assertEquals(points.last(), simplified.last())
        val few = points.take(10)
        assertSame(few, TraceSimplifier.simplify(few, 2_000))
    }

    @Test
    fun conserva_la_traza_completa_incluido_un_tramo_fuera_de_ruta_y_vuelta() {
        // 500 m al norte, 200 m al este (fuera de ruta), vuelta de 200 m al oeste y otros 500 m al norte.
        val mPerLon = 111_195.0 * Math.cos(Math.toRadians(37.15))
        val a = LatLng(37.15 + 500.0 / 111_195.0, -1.89)
        val tip = LatLng(a.lat, a.lon + 200.0 / mPerLon)
        val end = LatLng(a.lat + 500.0 / 111_195.0, a.lon)
        val walked = RouteGeometry(listOf(start, a, tip, a, end))
        val fixes = TraceSimulator(walked).fixes(speedMps = 5.0, seed = 5L, noiseSigmaM = 2.0)

        val track = record(fixes).track

        // Llega hasta la punta del desvío (la media móvil recorta un poco la vuelta en U) y hasta el final.
        assertTrue(track.minOf { dist(it, tip) } < 15.0, "no llega al tramo fuera de ruta")
        assertTrue(dist(track.last(), end) < 10.0)
        // Todo el recorrido real queda cubierto: ningún punto limpio a más de 12 m de la traza.
        TraceSimulator(walked).raw(5.0).forEach { r ->
            assertTrue(track.minOf { dist(it, r.point) } < 12.0, "hueco en la traza a ${r.alongM} m")
        }
        // Sin simplificar: a 5 m/s con fixes cada segundo, casi un punto por fix.
        assertTrue(track.size >= fixes.size * 0.85, "${track.size} puntos de ${fixes.size} fixes")
    }

    @Test
    fun una_ruta_larga_no_se_recorta_a_2000_puntos() {
        val long = RouteGeometry(listOf(start, LatLng(37.15 + 20_000.0 / 111_195.0, -1.89)))
        val track = record(TraceSimulator(long).fixes(speedMps = 5.0)).track   // 4000 fixes, 20 km

        assertTrue(track.size > 3_900, "${track.size}")
        assertTrue(dist(track.first(), start) < 1.0)
    }

    @Test
    fun a_pie_un_punto_cada_pocos_metros_y_sin_huecos() {
        val track = record(TraceSimulator(straight).fixes(speedMps = 1.4, seed = 9L, noiseSigmaM = 2.5)).track

        val gaps = track.zipWithNext { p, q -> dist(p, q) }
        assertTrue(gaps.max() < 10.0, "hueco de ${gaps.max()} m")
        assertTrue(track.size > straight.lengthM / 6.0, "${track.size}")
    }

    @Test
    fun grabacion_con_pausa_no_cuenta_lo_andado_en_pausa_ni_su_tiempo() {
        val sim = TraceSimulator(straight)
        val first = sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 500.0)                                  // t 0..100 s
        val whilePaused = sim.fixes(speedMps = 5.0, fromM = 500.0, toM = 750.0, startTimeMs = 101_000L) // t 101..151 s
        val second = sim.fixes(speedMps = 5.0, fromM = 750.0, toM = 1_000.0, startTimeMs = 152_000L)    // t 152..202 s
        val recorder = TripRecorder()

        first.forEach(recorder::add)
        recorder.pause()
        assertTrue(recorder.isPaused)
        whilePaused.forEach(recorder::add)
        recorder.resume()
        second.forEach(recorder::add)
        val summary = recorder.summary()

        assertEquals(750.0, summary.distanceM, 2.0)             // 500 + 250, sin los 250 m de la pausa
        assertEquals(52.0, summary.pausedS, 0.001)              // del último fix antes de pausar al primero después
        assertEquals(202.0, summary.elapsedS, 0.001)
        assertEquals(150.0, summary.activeS, 0.001)
        assertEquals(150.0, summary.movingTimeS, 2.0)
        assertEquals(18.0, summary.avgSpeedKmh, 0.4)
        // Ningún punto de la traza cae en el tramo andado en pausa (la línea salta de 500 a 750 m).
        val alongs = summary.track.map { (it.lat - start.lat) * 111_195.0 }
        assertTrue(alongs.none { it in 510.0..740.0 }, "hay puntos grabados en pausa")
        assertTrue(alongs.any { it in 745.0..760.0 } && alongs.last() > 990.0)
    }

    @Test
    fun pausar_dos_veces_o_reanudar_sin_pausa_no_hace_nada_raro() {
        val sim = TraceSimulator(straight)
        val recorder = TripRecorder()
        recorder.resume()                                        // sin pausa: nada
        sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 500.0).forEach(recorder::add)
        recorder.pause()
        recorder.pause()
        recorder.resume()
        recorder.resume()
        sim.fixes(speedMps = 5.0, fromM = 500.0, toM = 1_000.0, startTimeMs = 101_000L).forEach(recorder::add)

        val summary = recorder.summary()
        assertEquals(1_000.0, summary.distanceM, 2.0)
        assertEquals(1.0, summary.pausedS, 0.001)                // solo el segundo entre el último fix y el siguiente
    }

    @Test
    fun instantanea_y_restauracion_siguen_como_una_reanudacion() {
        val sim = TraceSimulator(straight)
        val before = TripRecorder()
        sim.fixes(speedMps = 5.0, fromM = 0.0, toM = 400.0).forEach(before::add)   // t 0..80 s
        val snapshot = before.snapshot()!!
        assertNull(TripRecorder().snapshot())

        // «Otro proceso»: restaura y sigue a partir de 600 m (lo de en medio no se grabó).
        val after = TripRecorder()
        after.restore(snapshot)
        sim.fixes(speedMps = 5.0, fromM = 600.0, toM = 1_000.0, startTimeMs = 140_000L).forEach(after::add)
        val summary = after.summary()

        assertEquals(snapshot.distanceM + 400.0, summary.distanceM, 3.0)
        assertEquals(60.0, summary.pausedS, 0.001)                 // del fix de los 80 s al de los 140 s
        assertEquals(snapshot.track, summary.track.take(snapshot.track.size))
        assertTrue(summary.track.last().lat > start.lat + 990.0 / 111_195.0)
    }

    /** Metros que recorre de verdad el simulador (se para en el último segundo entero, no en el final exacto). */
    private fun covered(geometry: RouteGeometry, speedMps: Double): Double = TraceSimulator(geometry).raw(speedMps).last().alongM

    private fun dist(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(a.lat)) * Math.cos(Math.toRadians(b.lat)) * Math.sin(dLon / 2).let { it * it }
        return 2 * 6_371_000.0 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h))
    }

    private fun outOf(fixes: List<LocationFix>): Double = (fixes.last().timeMs - fixes.first().timeMs) / 1_000.0
}
