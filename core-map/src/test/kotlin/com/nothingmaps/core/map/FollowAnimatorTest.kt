package com.nothingmaps.core.map

import com.nothingmaps.core.model.LatLng
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FollowAnimatorTest {
    private val h = 2400
    private val start = LatLng(37.15, -1.89)
    private val frameMs = 16L
    private val t0 = 100_000L

    // ---- Paso puro del suavizado (con dt) --------------------------------------------------------------

    @Test
    fun elSuavizadoNoDependeDeLosFps() {
        val tau = 0.22
        val one = Smoothing.bearingStep(350f, 40f, 0.032, tau)
        val two = Smoothing.bearingStep(Smoothing.bearingStep(350f, 40f, 0.016, tau), 40f, 0.016, tau)
        assertEquals(one, two, 1e-3f)
        val a = LatLng(37.0, -1.0)
        val b = LatLng(37.001, -1.001)
        val p1 = Smoothing.positionStep(a, b, 0.05, 0.3)
        val p2 = Smoothing.positionStep(Smoothing.positionStep(a, b, 0.025, 0.3), b, 0.025, 0.3)
        assertTrue(Smoothing.distanceM(p1, p2) < 1e-6)
    }

    @Test
    fun elRumboGiraPorElCaminoCorto() {
        // De 350° a 10° son 20° pasando por el norte, no 340° hacia atrás. En un τ se cierra el 63 %.
        val b = Smoothing.bearingStep(350f, 10f, 0.22, 0.22)
        assertEquals(2.64f, b, 0.05f)
        assertEquals(-20f, Smoothing.angleDelta(10f, 350f), 1e-4f)
        // Tras 5τ queda a menos del 1 % del hueco.
        var x = 0f
        repeat(69) { x = Smoothing.bearingStep(x, 90f, 0.016, 0.22) }
        assertTrue(abs(90f - x) < 0.9f)
    }

    @Test
    fun elMuelleNoDependeDeLosFpsYNoSePasa() {
        // 30 fps y 120 fps acaban casi en el mismo sitio tras 1 s (la aproximación de SmoothDamp es de 3.er orden).
        fun run(dt: Double): Pair<Double, Double> {
            var x = 0.0
            var v = 0.0
            var t = 0.0
            while (t < 1.0 - 1e-9) {
                val (nx, nv) = Smoothing.smoothDamp(x, 90.0, v, 0.9, 120.0, dt)
                assertTrue(nx <= 90.0 + 1e-9, "no se pasa del objetivo")
                x = nx
                v = nv
                t += dt
            }
            return x to v
        }
        val (x30, v30) = run(1.0 / 30)
        val (x120, v120) = run(1.0 / 120)
        assertEquals(x120, x30, 1.0)
        assertEquals(v120, v30, 2.0)
        // Muelle crítico con smoothTime 0,9 s: en 1 s ha cerrado ~2/3 del hueco (no todo, ni se ha parado).
        assertTrue(x120 in 55.0..65.0, "cerrado $x120°")
        assertTrue(v120 > 10.0, "sigue girando a $v120 °/s")
    }

    @Test
    fun elMuelleDelRumboVaPorElCaminoCorto() {
        val (b, v) = Smoothing.bearingDamp(350f, 10f, 0.0, 0.9, 120.0, 0.1)
        assertTrue(b > 350f || b < 10f, "de 350° a 10° pasa por el norte: $b")
        assertTrue(v > 0.0)
    }

    @Test
    fun laPrediccionTieneTopeYNoPasaDelSiguienteFix() {
        assertEquals(0.5, Smoothing.predictionHorizon(0.5, 1.0, 1.2), 1e-9)
        assertEquals(1.0, Smoothing.predictionHorizon(1.1, 1.0, 1.2), 1e-9) // espera al siguiente fix
        assertEquals(1.2, Smoothing.predictionHorizon(1.5, 2.0, 1.2), 1e-9) // fixes lentos: tope 1,2 s
        assertEquals(1.0, Smoothing.predictionHorizon(2.5, 1.0, 1.2), 1e-9) // el fix no llega: se queda, no vuelve atrás
        assertEquals(0.0, Smoothing.predictionHorizon(-0.01, 1.0, 1.2), 1e-9)
    }

    // ---- Puck / flecha ------------------------------------------------------------------------------------

    @Test
    fun sinPuckNiSeguimientoNoHayBucle() {
        val anim = FollowAnimator()
        val frame = anim.frame(t0, PaddingPx.Zero, h)
        assertNull(frame.lead)
        assertNull(frame.camera)
        assertFalse(frame.animating)
        anim.onLead(start, 10f, null, null, t0)
        val still = anim.frame(t0 + frameMs, PaddingPx.Zero, h)
        assertNotNull(still.lead)
        assertNull(still.camera) // sin seguimiento no se mueve la cámara
        assertFalse(still.animating) // parado y ya en su sitio: el bucle se para
    }

    @Test
    fun laFlechaNoVaUnSegundoPorDetras() {
        val v = 14.0 // m/s hacia el norte (50 km/h)
        val anim = FollowAnimator()
        anim.setMode(FollowMode.RumboArriba(17.0, 45.0), null, t0)
        fun truth(t: Long) = Smoothing.offset(start, 0.0, v * (t - t0) / 1000.0)
        var nextFix = t0
        var previous: LatLng? = null
        var maxLag = 0.0
        var t = t0
        while (t <= t0 + 10_000) {
            if (t >= nextFix) {
                anim.onLead(truth(t), 0f, null, null, t)
                nextFix += 1000
            }
            val frame = anim.frame(t, PaddingPx.Zero, h)
            val lead = frame.lead!!
            previous?.let { assertTrue(lead.position.lat >= it.lat - 1e-12, "nunca hacia atrás") }
            previous = lead.position
            if (t > t0 + 3000) maxLag = maxOf(maxLag, Smoothing.distanceM(lead.position, truth(t)))
            assertTrue(frame.animating)
            t += frameMs
        }
        // Muelle de 0,3 s hacia un objetivo extrapolado: ~4 m de retraso, no los 14 m de un segundo.
        assertTrue(maxLag < 0.4 * v, "retraso $maxLag m")
    }

    @Test
    fun conVelocidadDelFixExtrapolaDesdeElPrimerTramo() {
        val anim = FollowAnimator()
        anim.onLead(start, 0f, null, null, t0)
        anim.frame(t0, PaddingPx.Zero, h)
        val second = Smoothing.offset(start, 0.0, 20.0)
        anim.onLead(second, 0f, 20f, 0f, t0 + 1000)
        var t = t0 + 1000
        var last = anim.frame(t, PaddingPx.Zero, h)
        while (t < t0 + 1900) {
            t += frameMs
            last = anim.frame(t, PaddingPx.Zero, h)
        }
        // A 0,9 s del fix ya va por delante de él (camino del siguiente), no parado en el fix.
        assertTrue(last.lead!!.position.lat > second.lat)
    }

    @Test
    fun siLosFixesDejanDeLlegarSeQuedaEnLaUltimaExtrapolacionSinRetroceder() {
        // 50 km/h hacia el norte y el GPS se calla (túnel): el puck llega a donde se esperaba el siguiente fix y se
        // queda ahí; nunca vuelve atrás al último fix (antes retrocedía ~14 m a esta velocidad, ~25 m a 90 km/h).
        val anim = FollowAnimator()
        var t = t0
        var k = 0
        var previousLat = Double.NEGATIVE_INFINITY
        var frame = anim.frame(t, PaddingPx.Zero, h)
        while (t < t0 + 20_000 && (t <= t0 + 3000 || frame.animating)) {
            if (k <= 3 && t >= t0 + k * 1000L) {
                anim.onLead(Smoothing.offset(start, 0.0, 14.0 * k), 0f, null, null, t)
                k++
            }
            frame = anim.frame(t, PaddingPx.Zero, h)
            val lat = frame.lead!!.position.lat
            assertTrue(lat >= previousLat - 1e-12, "retrocede en t=${t - t0} ms")
            previousLat = lat
            t += frameMs
        }
        assertFalse(frame.animating)
        val expected = Smoothing.offset(start, 0.0, 42.0 + 14.0) // último fix + 1 s de extrapolación
        assertTrue(Smoothing.distanceM(frame.lead!!.position, expected) < 0.05)
    }

    @Test
    fun unSaltoGrandeSeColocaSinDeslizar() {
        val anim = FollowAnimator()
        anim.onLead(start, null, null, null, t0)
        anim.frame(t0, PaddingPx.Zero, h)
        val far = Smoothing.offset(start, 2000.0, 0.0)
        anim.onLead(far, null, null, null, t0 + 1000)
        val frame = anim.frame(t0 + 1016, PaddingPx.Zero, h)
        assertTrue(Smoothing.distanceM(frame.lead!!.position, far) < 0.01)
    }

    @Test
    fun laBrujulaA50HzGiraSinEscalones() {
        val anim = FollowAnimator()
        anim.onLead(start, 0f, null, null, t0)
        var heading = 0f
        var lastShown = 0f
        var maxStep = 0f
        var t = t0
        var nextCompass = t0
        while (t <= t0 + 3000) {
            if (t >= nextCompass && heading < 45f) {
                heading += 1f
                anim.onLead(start, heading, null, null, t)
                nextCompass += 20
            }
            val shown = anim.frame(t, PaddingPx.Zero, h).lead!!.bearing!!
            maxStep = maxOf(maxStep, abs(Smoothing.angleDelta(lastShown, shown)))
            lastShown = shown
            t += frameMs
        }
        assertTrue(maxStep < 2f, "paso máximo $maxStep°")
        assertEquals(45f, lastShown, 0.1f)
    }

    // ---- Cámara ---------------------------------------------------------------------------------------

    @Test
    fun rumboArribaGiraConElRumboDeLaRutaSinTirones() {
        val anim = FollowAnimator()
        val mode = FollowMode.RumboArriba(17.0, 45.0)
        anim.setMode(mode, null, t0)
        // 3 s hacia el norte y luego gira 90° al este: el rumbo lo da la ruta, no el fix.
        fun fixAt(k: Int): Pair<LatLng, Float> =
            if (k <= 3) Smoothing.offset(start, 0.0, 14.0 * k) to 0f else Smoothing.offset(start, 14.0 * (k - 3), 42.0) to 90f
        var nextK = 0
        var t = t0
        var lastBearing: Float? = null
        var maxStep = 0f
        var turnedAt: Long? = null
        while (t <= t0 + 7000) {
            if (t >= t0 + nextK * 1000L) {
                val (p, b) = fixAt(nextK)
                anim.onLead(p, b, null, null, t)
                nextK++
            }
            val frame = anim.frame(t, PaddingPx.Zero, h)
            val lead = frame.lead!!
            val camera = frame.camera!!
            if (t > t0 + FollowAnimator.INTRO_MS) {
                // La cámara va con la flecha en el mismo fotograma: posición y rumbo idénticos, flecha al 70 %.
                assertEquals(lead.position, camera.target)
                assertEquals(lead.bearing!!, camera.bearing, 1e-4f)
                assertEquals(17.0, camera.zoom, 1e-9)
                assertEquals(45.0, camera.pitch, 1e-9)
                assertEquals(PaddingPx(0, 960, 0, 0), camera.padding)
            }
            lastBearing?.let { maxStep = maxOf(maxStep, abs(Smoothing.angleDelta(it, camera.bearing))) }
            lastBearing = camera.bearing
            if (turnedAt == null && camera.bearing in 89f..91f) turnedAt = t
            t += frameMs
        }
        // Sin escalones: un giro de 90° de golpe se reparte (muelle de 0,9 s: pico ~74 °/s = ~1,2° por fotograma).
        assertTrue(maxStep < 1.5f, "paso máximo $maxStep°")
        assertNotNull(turnedAt)
        assertTrue(turnedAt - (t0 + 4000) < 3500, "tarda ${turnedAt - (t0 + 4000)} ms en girar")
    }

    @Test
    fun enUnaCurvaConRumboA1HzNoSeParaEntreFixes() {
        // A pie/bici/coche el rumbo es el de la ruta en el punto proyectado: llega a escalones con cada fix (1 Hz).
        // En una curva de 15° por segundo, el giro tiene que verse continuo: nunca parado, sin acelerones.
        val anim = FollowAnimator()
        anim.setMode(FollowMode.RumboArriba(17.0, 0.0), null, t0)
        var t = t0
        var k = 0
        var last: Float? = null
        var minStep = Float.MAX_VALUE
        var maxStep = 0f
        while (t <= t0 + 8000) {
            if (t >= t0 + k * 1000L) {
                anim.onLead(Smoothing.offset(start, 0.0, 5.0 * k), 15f * k, null, null, t)
                k++
            }
            val camera = anim.frame(t, PaddingPx.Zero, h).camera!!
            if (t in (t0 + 3000)..(t0 + 7000)) {
                last?.let {
                    val step = abs(Smoothing.angleDelta(it, camera.bearing))
                    minStep = minOf(minStep, step)
                    maxStep = maxOf(maxStep, step)
                }
            }
            last = camera.bearing
            t += frameMs
        }
        // 15 °/s = 0,24° por fotograma de media: el muelle oscila entre ~10 y ~18 °/s, nunca se queda quieto.
        assertTrue(minStep > 0.1f, "se para: paso mínimo $minStep°")
        assertTrue(maxStep < 0.4f, "acelerón: paso máximo $maxStep°")
    }

    @Test
    fun entradaAnimadaEnElPrimerFix() {
        val anim = FollowAnimator()
        val mode = FollowMode.RumboArriba(17.0, 45.0)
        anim.setMode(mode, null, t0)
        anim.onLead(start, 30f, null, null, t0)
        val first = anim.frame(t0 + frameMs, PaddingPx.Zero, h)
        assertEquals(17.0 - FollowAnimator.INTRO_ZOOM_OUT, first.camera!!.zoom, 1e-9)
        assertEquals(0.0, first.camera.pitch, 1e-9)
        assertTrue(first.animating)
        var t = t0 + frameMs
        var frame = first
        while (frame.animating) {
            t += frameMs
            frame = anim.frame(t, PaddingPx.Zero, h)
        }
        assertEquals(17.0, frame.camera!!.zoom, 1e-9)
        assertEquals(45.0, frame.camera.pitch, 1e-9)
        assertEquals(30f, frame.camera.bearing, 1e-4f)
        assertTrue(t - t0 <= FollowAnimator.INTRO_MS + 2 * frameMs)
    }

    @Test
    fun pedirElMismoModoNoReiniciaNada() {
        val anim = FollowAnimator()
        assertTrue(anim.setMode(FollowMode.NorteArriba(16.0), null, t0))
        assertFalse(anim.setMode(FollowMode.NorteArriba(16.0), null, t0 + 5))
    }

    @Test
    fun elZoomPorVelocidadSeRampaConLaCamaraPegada() {
        val anim = FollowAnimator()
        anim.setMode(FollowMode.RumboArriba(17.5, 45.0), null, t0)
        anim.onLead(start, 0f, null, null, t0)
        var t = t0
        var frame = anim.frame(t, PaddingPx.Zero, h)
        while (frame.animating) {
            t += frameMs
            frame = anim.frame(t, PaddingPx.Zero, h)
        }
        val current = frame.camera!!
        assertTrue(anim.setMode(FollowMode.RumboArriba(16.5, 45.0), current, t))
        val rampStart = t
        var previousZoom = current.zoom
        var nearAt: Long? = null
        do {
            t += frameMs
            frame = anim.frame(t, PaddingPx.Zero, h)
            val cam = frame.camera!!
            if (nearAt == null && abs(cam.zoom - 16.5) < 0.02) nearAt = t
            assertEquals(frame.lead!!.position, cam.target) // no se despega de la flecha
            assertTrue(cam.zoom <= previousZoom + 1e-9)
            assertEquals(PaddingPx(0, 960, 0, 0), cam.padding)
            previousZoom = cam.zoom
        } while (frame.animating && t < rampStart + 5_000)
        assertFalse(frame.animating)
        assertEquals(16.5, previousZoom, 1e-9)
        assertTrue(nearAt!! - rampStart < 2_000, "tarda ${nearAt - rampStart} ms en llegar a 0,02 del zoom")
    }

    @Test
    fun elZoomPorVelocidadNoRespira() {
        // Coche acelerando: cada segundo llega un zoom algo menor (NavCamera por km/h). Antes cada cambio reiniciaba
        // una rampa de 750 ms que arranca y acaba parada: el zoom avanzaba a tirones cada segundo («respiraba»).
        // Con el muelle, el zoom baja de forma continua: nunca se para entre un cambio y el siguiente.
        val anim = FollowAnimator()
        anim.onLead(start, 0f, null, null, t0)
        anim.setMode(FollowMode.RumboArriba(17.5, 45.0), null, t0)
        var t = t0
        while (t < t0 + FollowAnimator.INTRO_MS + 200) {
            anim.frame(t, PaddingPx.Zero, h)
            t += frameMs
        }
        var zoomTarget = 17.5
        var nextChange = t
        var lastZoom: Double? = null
        val steps = mutableListOf<Double>()
        val end = t + 8_000
        while (t < end) {
            if (t >= nextChange) {
                zoomTarget -= 0.03 // +2 km/h por segundo
                anim.setMode(FollowMode.RumboArriba(zoomTarget, 45.0), anim.frame(t, PaddingPx.Zero, h).camera, t)
                nextChange += 1000
            }
            val zoom = anim.frame(t, PaddingPx.Zero, h).camera!!.zoom
            if (t > end - 5_000) lastZoom?.let { steps += it - zoom }
            lastZoom = zoom
            t += frameMs
        }
        val mean = steps.average()
        assertTrue(mean > 0.0)
        assertTrue(steps.all { it > 0.15 * mean }, "se para: paso mínimo ${steps.min()} (media $mean)")
    }

    @Test
    fun recentrarFundeDesdeLaCamaraActual() {
        val anim = FollowAnimator()
        anim.onLead(start, 90f, null, null, t0)
        anim.frame(t0, PaddingPx.Zero, h)
        val elsewhere = CameraFrame(Smoothing.offset(start, 500.0, 500.0), 15.0, 0f, 0.0, PaddingPx.Zero)
        assertTrue(anim.setMode(FollowMode.RumboArriba(17.0, 45.0), elsewhere, t0 + 100))
        val first = anim.frame(t0 + 100, PaddingPx.Zero, h).camera!!
        assertTrue(Smoothing.distanceM(first.target, elsewhere.target) < 0.01) // arranca donde estaba
        assertEquals(15.0, first.zoom, 1e-9)
        var t = t0 + 100
        var frame = anim.frame(t, PaddingPx.Zero, h)
        while (frame.animating) {
            t += frameMs
            frame = anim.frame(t, PaddingPx.Zero, h)
        }
        val end = frame.camera!!
        assertEquals(frame.lead!!.position, end.target)
        assertEquals(90f, end.bearing, 1e-3f)
        assertEquals(17.0, end.zoom, 1e-9)
        assertEquals(PaddingPx(0, 960, 0, 0), end.padding)
    }

    @Test
    fun alTocarElMapaDejaDeSeguir() {
        val anim = FollowAnimator()
        anim.setMode(FollowMode.NorteArriba(16.0), null, t0)
        anim.onLead(start, null, null, null, t0)
        assertNotNull(anim.frame(t0, PaddingPx.Zero, h).camera)
        assertTrue(anim.setMode(FollowMode.Ninguno, null, t0 + 10))
        val frame = anim.frame(t0 + 20, PaddingPx.Zero, h)
        assertNull(frame.camera)
        assertFalse(frame.animating)
    }

    @Test
    fun laEntradaDelCocheFundeDesdeLaRutaEnteraConElFundidoLargo() {
        // Coche: el puck ya existe (Inicio) y la navegación entra desde la ruta entera encajada: no hay «primer fix».
        val anim = FollowAnimator()
        anim.onLead(start, 90f, null, null, t0)
        anim.frame(t0, PaddingPx.Zero, h)
        val overview = CameraFrame(Smoothing.offset(start, 3000.0, 4000.0), 12.0, 0f, 0.0, PaddingPx(80, 80, 80, 80))
        assertTrue(anim.setMode(FollowMode.RumboArriba(17.0, 45.0), overview, t0 + 100, intro = true))
        val first = anim.frame(t0 + 100, PaddingPx.Zero, h).camera!!
        assertTrue(Smoothing.distanceM(first.target, overview.target) < 0.01) // arranca en la ruta entera
        assertEquals(12.0, first.zoom, 1e-9)
        var t = t0 + 100
        var frame = anim.frame(t, PaddingPx.Zero, h)
        while (frame.animating) {
            t += frameMs
            frame = anim.frame(t, PaddingPx.Zero, h)
        }
        // Dura lo de la entrada del móvil (1,4 s), no lo de recentrar (0,75 s), y acaba en la flecha.
        assertTrue(t - (t0 + 100) > FollowAnimator.EASE_MS + 200, "dura ${t - t0 - 100} ms")
        assertTrue(t - (t0 + 100) <= FollowAnimator.INTRO_MS + 2 * frameMs)
        assertEquals(frame.lead!!.position, frame.camera!!.target)
        assertEquals(17.0, frame.camera.zoom, 1e-9)
        assertEquals(45.0, frame.camera.pitch, 1e-9)
    }

    @Test
    fun laEntradaPendienteArrancaDesdeElEncuadreQueSeColocaDespues() {
        // La escena (seguir + primera flecha) llega antes que el mapa; el encuadre de la ruta, pendiente, se aplica en
        // el primer fotograma: la entrada sale de él y no de INTRO_ZOOM_OUT niveles más lejos.
        val anim = FollowAnimator()
        anim.setMode(FollowMode.RumboArriba(17.0, 45.0), null, t0)
        anim.onLead(start, 30f, null, null, t0, current = null)
        assertTrue(anim.needsIntroOrigin)
        val fitted = CameraFrame(Smoothing.offset(start, 2000.0, 0.0), 13.0, 0f, 0.0, PaddingPx.Zero)
        val first = anim.frame(t0 + frameMs, PaddingPx.Zero, h, placed = fitted).camera!!
        assertFalse(anim.needsIntroOrigin)
        assertEquals(13.0, first.zoom, 1e-9)
        assertTrue(Smoothing.distanceM(first.target, fitted.target) < 0.01)
    }

    @Test
    fun sinCamaraColocadaLaEntradaSigueViniendoDeLejos() {
        val anim = FollowAnimator()
        anim.setMode(FollowMode.RumboArriba(17.0, 45.0), null, t0)
        anim.onLead(start, 30f, null, null, t0)
        val first = anim.frame(t0 + frameMs, PaddingPx.Zero, h, placed = null).camera!!
        assertEquals(17.0 - FollowAnimator.INTRO_ZOOM_OUT, first.zoom, 1e-9)
    }
}
