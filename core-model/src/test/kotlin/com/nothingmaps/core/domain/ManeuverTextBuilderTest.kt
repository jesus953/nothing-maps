package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ManeuverKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ManeuverTextBuilderTest {
    private val builder = ManeuverTextBuilder()

    @Test
    fun inicio_sal_por_x() {
        assertEquals(
            "Sal por Calle Mayor",
            builder.instruction(ManeuverKind.RECTO, "Calle Mayor", null, isStart = true, isSteps = false, toward = null),
        )
    }

    @Test
    fun continua_recto_por_x() {
        assertEquals(
            "Continúa recto por Avenida del Mar",
            builder.instruction(ManeuverKind.RECTO, "Avenida del Mar", null, isStart = false, isSteps = false, toward = null),
        )
    }

    @Test
    fun gira_a_la_derecha_por_x() {
        assertEquals(
            "Gira a la derecha por Ronda Norte",
            builder.instruction(ManeuverKind.DERECHA, "Ronda Norte", null, isStart = false, isSteps = false, toward = null),
        )
    }

    @Test
    fun gira_a_la_izquierda_por_x() {
        assertEquals(
            "Gira a la izquierda por Calle Cantarranas",
            builder.instruction(ManeuverKind.IZQUIERDA, "Calle Cantarranas", null, isStart = false, isSteps = false, toward = null),
        )
    }

    @Test
    fun gira_ligeramente_a_la_derecha_hacia_x() {
        assertEquals(
            "Gira ligeramente a la derecha hacia Nira",
            builder.instruction(ManeuverKind.LEVE_DERECHA, null, null, isStart = false, isSteps = false, toward = "Nira"),
        )
    }

    @Test
    fun gira_ligeramente_a_la_izquierda_hacia_x() {
        assertEquals(
            "Gira ligeramente a la izquierda hacia Olmar",
            builder.instruction(ManeuverKind.LEVE_IZQUIERDA, null, null, isStart = false, isSteps = false, toward = "Olmar"),
        )
    }

    @Test
    fun cambia_de_sentido_en_x() {
        assertEquals(
            "Cambia de sentido en Ronda Norte",
            builder.instruction(ManeuverKind.CAMBIO_SENTIDO, "Ronda Norte", null, isStart = false, isSteps = false, toward = null),
        )
    }

    @Test
    fun en_la_rotonda_toma_la_2a_salida_hacia_x() {
        assertEquals(
            "En la rotonda, toma la 2.ª salida hacia X",
            builder.instruction(ManeuverKind.ROTONDA, null, 2, isStart = false, isSteps = false, toward = "X"),
        )
    }

    @Test
    fun gira_a_la_derecha_y_toma_el_sendero() {
        assertEquals(
            "Gira a la derecha y toma el Sendero del Castillo",
            builder.instruction(ManeuverKind.DERECHA, "Sendero del Castillo", null, isStart = false, isSteps = false, toward = null),
        )
    }

    @Test
    fun sube_las_escaleras() {
        assertEquals(
            "Sube las escaleras",
            builder.instruction(ManeuverKind.RECTO, null, null, isStart = false, isSteps = true, toward = null),
        )
    }

    @Test
    fun has_llegado() {
        assertEquals(
            "Has llegado",
            builder.instruction(ManeuverKind.LLEGADA, null, null, isStart = false, isSteps = false, toward = null),
        )
    }
}
