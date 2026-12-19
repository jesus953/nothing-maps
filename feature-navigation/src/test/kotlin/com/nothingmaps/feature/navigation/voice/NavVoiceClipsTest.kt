package com.nothingmaps.feature.navigation.voice

import com.nothingmaps.core.model.AnnounceStage
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavVoiceClipsTest {

    private fun maneuver(kind: ManeuverKind, exit: Int? = null) = Maneuver(
        kind = kind, instruction = "", streetName = null, distanceM = 0.0, durationS = 0.0, point = LatLng(0.0, 0.0),
        offsetM = 0.0, shapeIndex = 0, bearingBefore = null, bearingAfter = null, exitNumber = exit,
    )

    @Test
    fun redondeaALaDistanciaGrabadaMasCercana() {
        assertEquals("hera_nav_derecha_300", NavVoice.clipFor(maneuver(ManeuverKind.DERECHA), AnnounceStage.LEJOS, 388.0))
        assertEquals("hera_nav_izquierda_100", NavVoice.clipFor(maneuver(ManeuverKind.IZQUIERDA), AnnounceStage.CERCA, 140.0))
        assertEquals("hera_nav_derecha_100", NavVoice.clipFor(maneuver(ManeuverKind.DERECHA), AnnounceStage.CERCA, 120.0))
        assertEquals("hera_nav_recto_50", NavVoice.clipFor(maneuver(ManeuverKind.RECTO), AnnounceStage.CERCA, 60.0))
        assertEquals("hera_nav_recto_50", NavVoice.clipFor(maneuver(ManeuverKind.RECTO), AnnounceStage.CERCA, 20.0))
        assertEquals("hera_nav_llegada_ahora", NavVoice.clipFor(maneuver(ManeuverKind.LLEGADA), AnnounceStage.AHORA, 20.0))
    }

    @Test
    fun rotondaConSalidaDiceElNumeroYSinElLaGenerica() {
        assertEquals("hera_nav_rotonda_2_200", NavVoice.clipFor(maneuver(ManeuverKind.ROTONDA, 2), AnnounceStage.LEJOS, 210.0))
        assertEquals("hera_nav_rotonda_2_400", NavVoice.clipFor(maneuver(ManeuverKind.ROTONDA, 2), AnnounceStage.LEJOS, 900.0))
        assertEquals("hera_nav_rotonda_ahora", NavVoice.clipFor(maneuver(ManeuverKind.ROTONDA, 7), AnnounceStage.AHORA, 10.0))
    }

    /** Toda combinación que puede pedir el locutor existe como grabación en core-ui (generar_frases.py). */
    @Test
    fun todasLasFrasesQuePideEstanGrabadas() {
        // Los clips solo van en la edición Completa.
        val raw = listOf(File("../app/src/completa/res/raw"), File("app/src/completa/res/raw")).first { it.isDirectory }
        val have = raw.list()!!.map { it.removeSuffix(".ogg") }.toSet()
        if (have.none { it.startsWith("hera_nav_") }) return // frases aún sin generar en esta máquina
        val missing = buildList {
            for (kind in ManeuverKind.entries) {
                val exits = if (kind == ManeuverKind.ROTONDA) listOf(null, 1, 2, 3, 4, 5) else listOf(null)
                for (exit in exits) for (stage in AnnounceStage.entries) for (d in listOf(50.0, 100.0, 150.0, 200.0, 300.0, 400.0)) {
                    val name = NavVoice.clipFor(maneuver(kind, exit), stage, d)!!
                    if (name !in have) add(name)
                }
            }
            (1..15).map { "hera_vamos_$it" }.filterNot { it in have }.let(::addAll)
        }.distinct()
        assertTrue("Faltan: $missing", missing.isEmpty())
    }
}
