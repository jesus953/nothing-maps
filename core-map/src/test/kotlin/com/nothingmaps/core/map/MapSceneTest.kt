package com.nothingmaps.core.map

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.TravelMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MapSceneTest {
    private val line = listOf(LatLng(37.0, -1.0), LatLng(37.01, -1.0))
    private val main = RouteDisplay("a", TravelMode.COCHE, line, RouteRole.PRINCIPAL, bubble = "3 min")
    private val alt = RouteDisplay("b", TravelMode.COCHE, line, RouteRole.ALTERNATIVA, bubble = "5 min")
    private val base = MapScene(
        routes = listOf(main, alt),
        markers = MapMarkers(
            puck = PuckMarker(LatLng(37.0, -1.0), 8f, 10f),
            destination = LatLng(37.02, -1.0),
            resultPins = listOf(ResultPin("p1", LatLng(37.0, -1.0), PoiCategory.entries.first())),
        ),
    )

    @Test
    fun sinNadaAplicadoSeAplicaTodo() {
        assertEquals(SceneChanges.ALL, SceneChanges.between(null, base))
    }

    @Test
    fun mismaEscenaNoTocaNada() {
        assertEquals(SceneChanges.NONE, SceneChanges.between(base, base))
        // Misma escena en objetos nuevos (recomposición): tampoco.
        val copy = base.copy(routes = base.routes.toList(), markers = base.markers.copy(resultPins = base.markers.resultPins.toList()))
        assertEquals(SceneChanges.NONE, SceneChanges.between(base, copy))
    }

    @Test
    fun laBrujulaSoloCambiaElPuck() {
        val turned = base.copy(markers = base.markers.copy(puck = base.markers.puck!!.copy(headingDeg = 11f)))
        assertEquals(SceneChanges(lead = true), SceneChanges.between(base, turned))
    }

    @Test
    fun recorridoNuevoRehaceRutasPeroNoBurbujas() {
        val advanced = base.copy(routes = listOf(main.copy(traveledM = 120.0), alt))
        val changes = SceneChanges.between(base, advanced)
        assertTrue(changes.routes)
        assertFalse(changes.bubbles)
        assertFalse(changes.fixedMarkers)
        assertFalse(changes.results)
    }

    @Test
    fun textoDeBurbujaNuevoRedibujaSoloEsaBurbuja() {
        val routes = listOf(main.copy(bubble = "4 min"), alt)
        val changes = SceneChanges.between(base, base.copy(routes = routes))
        assertTrue(changes.routes)
        assertTrue(changes.bubbles)
        val applied = bubbleKeys(base.routes)
        val update = bubbleUpdate(applied, routes)
        assertEquals(listOf("a"), update.draw.map { it.id })
        assertEquals(emptyList(), update.remove)
    }

    @Test
    fun burbujaQueDesapareceSeQuitaDelEstilo() {
        val update = bubbleUpdate(bubbleKeys(base.routes), listOf(main))
        assertEquals(emptyList(), update.draw)
        assertEquals(listOf("bubble-b"), update.remove)
    }

    @Test
    fun destinoPaddingYPoiOcultoSeDetectanAparte() {
        val moved = base.copy(markers = base.markers.copy(destination = LatLng(37.03, -1.0)))
        assertEquals(SceneChanges(fixedMarkers = true), SceneChanges.between(base, moved))
        val withOrigin = base.copy(markers = base.markers.copy(origin = LatLng(37.01, -1.0)))
        assertEquals(SceneChanges(fixedMarkers = true), SceneChanges.between(base, withOrigin))
        val padded = base.copy(contentPadding = PaddingPx(0, 0, 0, 300))
        assertEquals(SceneChanges(padding = true), SceneChanges.between(base, padded))
        val hidden = base.copy(hidePoiAt = LatLng(37.0, -1.0))
        assertEquals(SceneChanges(hidePoi = true), SceneChanges.between(base, hidden))
        val static = base.copy(staticDestination = true, gesturesEnabled = false)
        assertEquals(SceneChanges(fixedMarkers = true, gestures = true), SceneChanges.between(base, static))
    }

    @Test
    fun marcadoresPropiosYGuardadosSeReescribenSoloSiCambian() {
        val pins = listOf(UserMarkerPin("m1", LatLng(37.0, -1.0), "punto", "Casa rural"))
        val withMarkers = base.copy(markers = base.markers.copy(userMarkers = pins))
        assertEquals(SceneChanges(userMarkers = true), SceneChanges.between(base, withMarkers))
        // Seleccionar uno (invertido) es un cambio de la fuente `user-markers`, nada más.
        val selected = withMarkers.copy(markers = withMarkers.markers.copy(userMarkers = listOf(pins[0].copy(selected = true))))
        assertEquals(SceneChanges(userMarkers = true), SceneChanges.between(withMarkers, selected))
        // Lista igual en otro objeto (recomposición): nada.
        val same = withMarkers.copy(markers = withMarkers.markers.copy(userMarkers = pins.toList()))
        assertEquals(SceneChanges.NONE, SceneChanges.between(withMarkers, same))
        val saved = base.copy(markers = base.markers.copy(savedPins = listOf(SavedPin("osm:1", LatLng(37.0, -1.0), "Bar", SavedPinKind.CASA))))
        assertEquals(SceneChanges(saved = true), SceneChanges.between(base, saved))
    }

    @Test
    fun focoAl70PorCientoDeLaAltura() {
        val h = 2400
        val padding = CameraFocus.padding(PaddingPx.Zero, h, 0.70f)
        assertEquals(PaddingPx(0, 960, 0, 0), padding)
        // MapLibre centra el objetivo en el hueco que deja el padding: (960 + 2400) / 2 = 1680 = 70 % de 2400.
        assertEquals(0.70, (padding.top + h - padding.bottom) / 2.0 / h, 1e-6)
    }

    @Test
    fun focoSobreElAreaUtilConHojasYTiras() {
        val content = PaddingPx(10, 100, 20, 500)
        val h = 2100
        val padding = CameraFocus.padding(content, h, 0.70f)
        val usable = h - content.top - content.bottom
        val focusY = (padding.top + h - padding.bottom) / 2.0
        assertEquals(content.top + 0.70 * usable, focusY, 1.0)
        assertEquals(10, padding.left)
        assertEquals(20, padding.right)
    }

    @Test
    fun focoCentradoYPorEncimaDelCentro() {
        assertEquals(PaddingPx(0, 0, 0, 0), CameraFocus.padding(PaddingPx.Zero, 2400, 0.5f))
        assertEquals(PaddingPx(0, 0, 0, 960), CameraFocus.padding(PaddingPx.Zero, 2400, 0.3f))
        assertEquals(0.5f, CameraFocus.focalYOf(FollowMode.NorteArriba(16.0)))
        assertEquals(0.70f, CameraFocus.focalYOf(FollowMode.RumboArriba(17.0, 45.0)))
    }
}
