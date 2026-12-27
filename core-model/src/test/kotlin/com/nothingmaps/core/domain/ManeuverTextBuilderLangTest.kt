package com.nothingmaps.core.domain

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.ManeuverKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ManeuverTextBuilderLangTest {
    private val builder = ManeuverTextBuilder()

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    private fun say(kind: ManeuverKind, street: String? = null, exit: Int? = null, start: Boolean = false, steps: Boolean = false, toward: String? = null) =
        builder.instruction(kind, street, exit, isStart = start, isSteps = steps, toward = toward)

    @Test
    fun ingles() = inLang(Lang.EN) {
        assertEquals("Head out on Main Street", say(ManeuverKind.RECTO, "Main Street", start = true))
        assertEquals("Head out", say(ManeuverKind.RECTO, start = true))
        assertEquals("Continue straight on Ocean Ave", say(ManeuverKind.RECTO, "Ocean Ave"))
        assertEquals("Turn right onto Calle Mayor", say(ManeuverKind.DERECHA, "Calle Mayor"))
        assertEquals("Turn left", say(ManeuverKind.IZQUIERDA))
        // La regla de «senda/pista» es solo del español.
        assertEquals("Turn right onto Camino de la Fuente", say(ManeuverKind.DERECHA, "Camino de la Fuente"))
        assertEquals("Bear left toward Murcia", say(ManeuverKind.LEVE_IZQUIERDA, "A-7", toward = "Murcia"))
        assertEquals("Make a U-turn on Paseo", say(ManeuverKind.CAMBIO_SENTIDO, "Paseo"))
        assertEquals("Take the stairs", say(ManeuverKind.RECTO, steps = true))
        assertEquals("You have arrived", say(ManeuverKind.LLEGADA))
    }

    @Test
    fun ingles_ordinales_de_rotonda() = inLang(Lang.EN) {
        assertEquals("At the roundabout, take the 1st exit", say(ManeuverKind.ROTONDA, exit = 1))
        assertEquals("At the roundabout, take the 2nd exit toward Centro", say(ManeuverKind.ROTONDA, exit = 2, toward = "Centro"))
        assertEquals("At the roundabout, take the 3rd exit", say(ManeuverKind.ROTONDA, exit = 3))
        assertEquals("At the roundabout, take the 4th exit", say(ManeuverKind.ROTONDA, exit = 4))
        assertEquals("At the roundabout, take the 11th exit", say(ManeuverKind.ROTONDA, exit = 11))
        assertEquals("At the roundabout, take the 12th exit", say(ManeuverKind.ROTONDA, exit = 12))
        assertEquals("At the roundabout, take the 21st exit", say(ManeuverKind.ROTONDA, exit = 21))
        assertEquals("At the roundabout, take an exit", say(ManeuverKind.ROTONDA))
    }

    @Test
    fun portugues_de_brasil() = inLang(Lang.PT) {
        assertEquals("Vire à direita em Rua Augusta", say(ManeuverKind.DERECHA, "Rua Augusta"))
        assertEquals("Vire à esquerda", say(ManeuverKind.IZQUIERDA))
        assertEquals("Mantenha-se à direita em direção a Centro", say(ManeuverKind.LEVE_DERECHA, toward = "Centro"))
        assertEquals("Na rotatória, pegue a 2ª saída em direção a Centro", say(ManeuverKind.ROTONDA, exit = 2, toward = "Centro"))
        assertEquals("Na rotatória, pegue uma saída", say(ManeuverKind.ROTONDA))
        assertEquals("Faça o retorno", say(ManeuverKind.CAMBIO_SENTIDO))
        assertEquals("Siga em frente", say(ManeuverKind.RECTO))
        assertEquals("Suba as escadas", say(ManeuverKind.RECTO, steps = true))
        assertEquals("Você chegou", say(ManeuverKind.LLEGADA))
    }

    @Test
    fun portugues_de_portugal() = inLang(Lang.PT_PT) {
        assertEquals("Vira à direita para Rua Augusta", say(ManeuverKind.DERECHA, "Rua Augusta"))
        assertEquals("Na rotunda, sai na 2.ª saída em direção a Centro", say(ManeuverKind.ROTONDA, exit = 2, toward = "Centro"))
        assertEquals("Inverte a marcha", say(ManeuverKind.CAMBIO_SENTIDO))
        assertEquals("Segue por Avenida da Liberdade", say(ManeuverKind.RECTO, "Avenida da Liberdade", start = true))
        assertEquals("Chegaste", say(ManeuverKind.LLEGADA))
    }

    @Test
    fun espanol_sin_cambios_aunque_se_fuerce() = inLang(Lang.ES) {
        assertEquals("Gira a la derecha y toma el Camino de la Fuente", say(ManeuverKind.DERECHA, "Camino de la Fuente"))
        assertEquals("En la rotonda, toma la 2.ª salida hacia Centro", say(ManeuverKind.ROTONDA, exit = 2, toward = "Centro"))
    }
}
