package com.nothingmaps.core.domain

import com.nothingmaps.core.model.LatLng
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteGeometryTest {

    @Test
    fun pointAt_y_project_son_inversas() {
        val geometry = RouteGeometry(
            listOf(
                LatLng(37.0000, -1.9000),
                LatLng(37.0020, -1.9000),
                LatLng(37.0020, -1.8980),
                LatLng(37.0040, -1.8960),
            ),
        )
        val m = geometry.lengthM * 0.4
        val p = geometry.pointAt(m)
        // windowM amplio: aqui se comprueba la inversa pointAt/project, no el recorte por ventana.
        val projection = geometry.project(p, windowM = geometry.lengthM)
        assertTrue(abs(projection.alongM - m) < 1.0, "along=${projection.alongM} esperado ~$m")
        assertTrue(projection.offsetM < 1.0, "offset=${projection.offsetM} esperado ~0")
    }

    @Test
    fun project_con_ventana_no_salta_al_tramo_de_vuelta() {
        // Sube ~222 m en dos tramos y vuelve exactamente al punto de partida (misma calle, ida y vuelta):
        // el punto de inicio y el de llegada coinciden en el espacio pero estan a ~445 m de distancia recorrida.
        val start = LatLng(37.0000, -1.9000)
        val mid = LatLng(37.0010, -1.9000)
        val turnaround = LatLng(37.0020, -1.9000)
        val geometry = RouteGeometry(listOf(start, mid, turnaround, mid, start))

        val nearStart = geometry.project(start, fromIndexHint = 0, windowM = 150.0)
        assertTrue(nearStart.alongM < 10.0, "deberia quedarse cerca del inicio, alongM=${nearStart.alongM}")

        val nearEnd = geometry.project(start, fromIndexHint = 3, windowM = 150.0)
        assertTrue(nearEnd.alongM > geometry.lengthM - 10.0, "deberia quedarse cerca del final, alongM=${nearEnd.alongM}")
    }

    @Test
    fun bounds_calcula_la_caja_delimitadora() {
        val geometry = RouteGeometry(
            listOf(
                LatLng(37.0000, -1.9100),
                LatLng(37.0100, -1.9000),
                LatLng(36.9950, -1.8900),
            ),
        )
        val bounds = geometry.bounds()
        assertEquals(36.9950, bounds.south)
        assertEquals(37.0100, bounds.north)
        assertEquals(-1.9100, bounds.west)
        assertEquals(-1.8900, bounds.east)
    }

    @Test
    fun split_corta_en_recorrido_y_restante() {
        val geometry = RouteGeometry(
            listOf(
                LatLng(37.0000, -1.9000),
                LatLng(37.0020, -1.9000),
                LatLng(37.0040, -1.9000),
            ),
        )
        val atM = geometry.lengthM / 2
        val (traveled, remaining) = geometry.split(atM)
        assertEquals(traveled.last(), remaining.first())
        assertTrue(traveled.size >= 2)
        assertTrue(remaining.size >= 2)
    }

    @Test
    fun bearingAt_hacia_el_norte_es_cero() {
        val geometry = RouteGeometry(listOf(LatLng(37.0000, -1.9000), LatLng(37.0020, -1.9000)))
        val bearing = geometry.bearingAt(1.0)
        assertTrue(bearing < 1.0 || bearing > 359.0, "esperado ~0 grados, actual $bearing")
    }

    @Test
    fun bearingAt_hacia_el_este_es_90() {
        val geometry = RouteGeometry(listOf(LatLng(37.0000, -1.9000), LatLng(37.0000, -1.8900)))
        val bearing = geometry.bearingAt(1.0)
        assertTrue(abs(bearing - 90.0) < 1.0, "esperado ~90 grados, actual $bearing")
    }
}
