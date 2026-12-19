package com.nothingmaps.glyph

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlyphNavigationMapperTest {
    private val m = GlyphNavigationMapper()
    private fun car(kind: ManeuverKind, d: Double) = GlyphNavInput(TravelMode.COCHE, kind, d)

    @Test fun lejos_es_idle() = assertEquals(NavGlyphFrame.IDLE, m.map(car(ManeuverKind.DERECHA, 900.0)))

    @Test fun aviso_solo_barra() {
        val f = m.map(car(ManeuverKind.DERECHA, 300.0))
        assertTrue(f.channels.isEmpty()); assertEquals(25, f.progress); assertEquals(NavGlyphFrame.ProgressZone.C1, f.progressZone)
    }

    @Test fun direccion_fija_a_150m() {
        val f = m.map(car(ManeuverKind.DERECHA, 140.0))
        assertEquals(Phone2.RIGHT, f.channels); assertTrue(f.anim == null)
    }

    @Test fun cuenta_atras_y_parpadeo() {
        val f = m.map(car(ManeuverKind.IZQUIERDA, 40.0))
        assertEquals(Phone2.LEFT, f.channels); assertEquals(NavGlyphFrame.ProgressZone.D1, f.progressZone)
        assertTrue(f.reverse); assertTrue(f.anim != null); assertEquals(40, f.progress)
    }

    @Test fun rotonda_gira_antihorario_en_espana() {
        val f = m.map(car(ManeuverKind.ROTONDA, 100.0))
        assertEquals(Phone2.RING_CCW, f.spin)
    }

    @Test fun recalculando_gana_a_todo() = assertEquals(NavGlyphFrame.RECALCULATING, m.map(car(ManeuverKind.DERECHA, 10.0).copy(offRoute = true)))

    @Test fun llegada() = assertEquals(NavGlyphFrame.ARRIVED, m.map(car(ManeuverKind.LLEGADA, 5.0)))
}
