package com.nothingmaps.feature.auto

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavigateRequestTest {

    @Test
    fun coordenadas_solas() {
        assertEquals(NavigateRequest.Point(37.1524, -1.8945, null), NavigateRequest.parse("geo:37.1524,-1.8945"))
    }

    @Test
    fun coordenadas_con_nombre_en_q() {
        assertEquals(
            NavigateRequest.Point(37.34, -2.29, "Suimasa"),
            NavigateRequest.parse("geo:0,0?q=37.34,-2.29(Suimasa)"),
        )
    }

    @Test
    fun texto_del_asistente() {
        assertEquals(NavigateRequest.Query("gasolinera más cercana"), NavigateRequest.parse("geo:0,0?q=gasolinera%20m%C3%A1s%20cercana"))
        assertEquals(NavigateRequest.Query("Nira"), NavigateRequest.parse("geo:0,0?q=Nira"))
    }

    @Test
    fun google_navigation() {
        assertEquals(NavigateRequest.Query("Montíba"), NavigateRequest.parse("google.navigation:q=Mont%C3%ADba"))
        assertEquals(NavigateRequest.Point(37.1, -1.8, null), NavigateRequest.parse("google.navigation:q=37.1,-1.8"))
    }

    @Test
    fun nada_que_navegar() {
        assertNull(NavigateRequest.parse(null))
        assertNull(NavigateRequest.parse("geo:0,0"))
        assertNull(NavigateRequest.parse("https://example.com"))
        assertNull(NavigateRequest.parse("geo:200,5"))
    }
}
