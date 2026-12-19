package com.nothingmaps.feature.auto.map

import com.nothingmaps.core.map.FollowMode
import com.nothingmaps.core.map.NavArrowMarker
import com.nothingmaps.core.map.NavCamera
import com.nothingmaps.core.map.PuckMarker
import com.nothingmaps.core.map.RouteDisplay
import com.nothingmaps.core.map.RouteRole
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cámara del coche (T9.5): escenas, +/−, recentrar y gestos, sin Android. */
class CarCameraPolicyTest {

    private val olmar = LatLng(37.1524, -1.8945)
    private val nira = LatLng(37.2433, -1.8590)
    private val main = RouteDisplay("r0", TravelMode.COCHE, listOf(olmar, LatLng(37.20, -1.87), nira), RouteRole.PRINCIPAL)
    private val alt = RouteDisplay("r1", TravelMode.COCHE, listOf(olmar, LatLng(37.19, -1.90), nira), RouteRole.ALTERNATIVA)
    private val puck = PuckMarker(olmar, 5f, null)

    private fun navigation(speedKmh: Int? = 50, route: RouteDisplay = main) =
        CarMapScene.Navigation(route, NavArrowMarker(olmar, 10f), speedKmh)

    @Test
    fun inicioSigueAlPuckNorteArribaAz16() {
        val policy = CarCameraPolicy()
        val commands = policy.onScene(CarMapScene.Explore(puck))
        assertEquals(listOf<CarCameraCommand>(CarCameraCommand.Follow(FollowMode.NorteArriba(16.0))), commands)
        assertTrue(policy.following)
    }

    @Test
    fun masYMenosEnInicioCambianElZoomSinDejarDeSeguirYConTope() {
        val policy = CarCameraPolicy()
        policy.onScene(CarMapScene.Explore(puck))
        assertEquals(CarCameraCommand.Follow(FollowMode.NorteArriba(17.0)), policy.onAction(CarMapAction.ZOOM_IN).single())
        repeat(5) { policy.onAction(CarMapAction.ZOOM_IN) }
        assertEquals(CarCameraCommand.Follow(FollowMode.NorteArriba(19.0)), policy.onAction(CarMapAction.ZOOM_IN).single())
        assertTrue(policy.following)
        // Cada fix nuevo sigue con el zoom elegido.
        assertEquals(CarCameraCommand.Follow(FollowMode.NorteArriba(19.0)), policy.onScene(CarMapScene.Explore(puck)).single())
    }

    @Test
    fun unGestoSueltaElSeguimientoYRecentrarVuelve() {
        val policy = CarCameraPolicy()
        policy.onScene(CarMapScene.Explore(puck))
        policy.onAction(CarMapAction.ZOOM_IN)
        policy.onUserGesture()
        assertFalse(policy.following)
        assertTrue(policy.onScene(CarMapScene.Explore(puck)).isEmpty(), "sin seguir, un fix nuevo no mueve la cámara")
        // +/− sin seguir: zoom libre.
        assertEquals(CarCameraCommand.FreeZoom(1.0), policy.onAction(CarMapAction.ZOOM_IN).single())
        val recenter = policy.onAction(CarMapAction.RECENTER)
        assertTrue(policy.following)
        assertEquals(CarCameraCommand.Follow(FollowMode.NorteArriba(16.0)), recenter.single(), "recentrar quita el ajuste")
    }

    @Test
    fun vistaPreviaEncajaRutasYDestinoUnaSolaVez() {
        val policy = CarCameraPolicy()
        policy.onScene(CarMapScene.Explore(puck))
        val fit = assertIs<CarCameraCommand.Fit>(policy.onScene(CarMapScene.Preview(listOf(alt, main), nira)).single())
        assertEquals(CarCameraPolicy.PREVIEW_FIT_MARGIN_DP, fit.marginDp)
        assertEquals(37.1524, fit.bounds.south, 1e-9)
        assertEquals(37.2433, fit.bounds.north, 1e-9)
        assertEquals(-1.90, fit.bounds.west, 1e-9)
        assertEquals(-1.8590, fit.bounds.east, 1e-9)
        // Elegir la otra ruta (tocándola) solo cambia los roles: la cámara no se mueve.
        val swapped = listOf(
            main.copy(role = RouteRole.ALTERNATIVA),
            alt.copy(role = RouteRole.PRINCIPAL),
        )
        assertTrue(policy.onScene(CarMapScene.Preview(swapped, nira)).isEmpty())
        // Rutas nuevas (otra petición): se vuelve a encajar.
        val other = alt.copy(id = "r2", geometry = listOf(olmar, LatLng(37.30, -1.80)))
        assertIs<CarCameraCommand.Fit>(policy.onScene(CarMapScene.Preview(listOf(other), LatLng(37.30, -1.80))).single())
    }

    @Test
    fun vistaPreviaSinRutasTodaviaCentraElDestino() {
        val policy = CarCameraPolicy()
        val command = policy.onScene(CarMapScene.Preview(emptyList(), nira)).single()
        assertEquals(CarCameraCommand.Center(nira, CarCameraPolicy.PREVIEW_POINT_ZOOM), command)
    }

    @Test
    fun enVistaPreviaElZoomEsLibreYRecentrarVuelveAEncajar() {
        val policy = CarCameraPolicy()
        policy.onScene(CarMapScene.Preview(listOf(main), nira))
        assertEquals(CarCameraCommand.FreeZoom(-1.0), policy.onAction(CarMapAction.ZOOM_OUT).single())
        assertFalse(policy.following)
        assertIs<CarCameraCommand.Fit>(policy.onAction(CarMapAction.RECENTER).single())
        assertTrue(policy.following)
    }

    @Test
    fun alEntrarEnNavegacionEncajaLaRutaYEntraALaFlechaConElFundidoLargo() {
        val policy = CarCameraPolicy()
        policy.onScene(CarMapScene.Preview(listOf(main, alt), nira))
        val commands = policy.onScene(navigation(speedKmh = 50))
        assertEquals(2, commands.size)
        val fit = assertIs<CarCameraCommand.Fit>(commands[0])
        assertEquals(CarCameraPolicy.ENTRY_FIT_MARGIN_DP, fit.marginDp)
        val follow = assertIs<CarCameraCommand.Follow>(commands[1])
        assertTrue(follow.intro)
        assertEquals(NavCamera.followFor(TravelMode.COCHE, 50), follow.mode)
        val mode = follow.mode as FollowMode.RumboArriba
        assertEquals(45.0, mode.pitch, 1e-9) // coche inclinado
        assertEquals(0.70f, mode.focalY) // flecha al 70 % del área estable
    }

    @Test
    fun enNavegacionElZoomSigueALaVelocidadYUnaRutaRecalculadaNoRepiteLaEntrada() {
        val policy = CarCameraPolicy()
        policy.onScene(navigation(speedKmh = 20))
        val faster = policy.onScene(navigation(speedKmh = 90)).single()
        assertEquals(CarCameraCommand.Follow(NavCamera.followFor(TravelMode.COCHE, 90)), faster)
        val recalculated = policy.onScene(navigation(speedKmh = 90, route = main.copy(id = "r9"))).single()
        assertFalse(assertIs<CarCameraCommand.Follow>(recalculated).intro)
    }

    @Test
    fun zoomManualDeNavegacionComoElMovilMasMenosDosYRecentrarLoQuita() {
        val policy = CarCameraPolicy()
        policy.onScene(navigation(speedKmh = 15))
        val base = NavCamera.zoomFor(TravelMode.COCHE, 15)
        repeat(4) { policy.onAction(CarMapAction.ZOOM_IN) }
        val zoomed = assertIs<CarCameraCommand.Follow>(policy.onScene(navigation(speedKmh = 15)).single())
        assertEquals(base + 2.0, (zoomed.mode as FollowMode.RumboArriba).zoom, 1e-9)
        assertTrue(policy.following)
        policy.onUserGesture()
        assertTrue(policy.onScene(navigation(speedKmh = 15)).isEmpty(), "tras mover el mapa no vuelve sola")
        val recenter = assertIs<CarCameraCommand.Follow>(policy.onAction(CarMapAction.RECENTER).single())
        assertFalse(recenter.intro)
        assertEquals(base, (recenter.mode as FollowMode.RumboArriba).zoom, 1e-9)
    }

    @Test
    fun aPieYEnBiciUsaLaCamaraDeSuModo() {
        val policy = CarCameraPolicy()
        val walk = main.copy(mode = TravelMode.PIE)
        val follow = assertIs<CarCameraCommand.Follow>(policy.onScene(navigation(route = walk)).last())
        assertEquals(NavCamera.followFor(TravelMode.PIE, 50), follow.mode)
    }

    @Test
    fun sinEscenaLosBotonesNoHacenNada() {
        assertTrue(CarCameraPolicy().onAction(CarMapAction.ZOOM_IN).isEmpty())
    }

    @Test
    fun unSoloPuntoNoSeEncaja() {
        assertNull(CarCameraPolicy.boundsOf(listOf(olmar, olmar)))
        assertNull(CarCameraPolicy.boundsOf(emptyList()))
    }
}
