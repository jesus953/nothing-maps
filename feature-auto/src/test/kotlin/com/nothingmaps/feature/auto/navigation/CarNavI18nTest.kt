package com.nothingmaps.feature.auto.navigation

import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.SpeedCameraKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** «Luego…» y avisos de radar del coche en inglés y portugués (el español está en `CarNavigationPresenterTest`). */
class CarNavI18nTest {

    private val format = FormatUseCase()

    private fun <T> inLang(lang: Lang, block: () -> T): T {
        Lang.forced = lang
        try {
            return block()
        } finally {
            Lang.forced = null
        }
    }

    @Test
    fun luego_en_ingles() = inLang(Lang.EN) {
        assertEquals("Roundabout, 2nd exit", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 2, null, "x"))
        assertEquals("Roundabout, 1st exit", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 1, null, "x"))
        assertEquals("Roundabout, 3rd exit", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 3, null, "x"))
        assertEquals("Roundabout, 11th exit", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 11, null, "x"))
        assertEquals("Roundabout", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, null, "Main St", "x"))
        assertEquals("Destination · Lidl", CarNavUiMapper.nextCue(ManeuverKind.LLEGADA, null, null, "x", "Lidl"))
        assertEquals("Destination", CarNavUiMapper.nextCue(ManeuverKind.LLEGADA, null, null, "x", null))
    }

    @Test
    fun luego_en_portugues() {
        inLang(Lang.PT) {
            assertEquals("Rotatória, 2ª saída", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 2, null, "x"))
            assertEquals("Rotatória", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, null, null, "x"))
        }
        inLang(Lang.PT_PT) {
            assertEquals("Rotunda, 2.ª saída", CarNavUiMapper.nextCue(ManeuverKind.ROTONDA, 2, null, "x"))
        }
    }

    @Test
    fun radares_en_ingles_y_portugues() {
        val s = CarNavFixtures.navigating(150.0)
        inLang(Lang.EN) {
            val fixed = CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.FIJO, 450.0, 80, false), s, format)
            assertEquals("Speed camera · 80", fixed.title)
            assertTrue(fixed.subtitle.startsWith("in "), fixed.subtitle)
            assertTrue(fixed.pill.startsWith("Camera 80 · "), fixed.pill)
            assertEquals("Red light camera", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.SEMAFORO, 300.0, null, false), s, format).title)
            val section = CarNavUiMapper.radarUi(
                RadarAlert(SpeedCameraKind.TRAMO, 2_100.0, 90, overLimit = false, inSection = true, sectionAverageKmh = 87), s, format,
            )
            assertEquals("Section · avg 87 / 90", section.title)
            assertTrue(section.subtitle.contains(" left"), section.subtitle)
        }
        inLang(Lang.PT) {
            assertEquals("Radar fixo · 80", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.FIJO, 450.0, 80, false), s, format).title)
            assertEquals("Trecho · 90", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.TRAMO, 300.0, 90, false), s, format).title)
        }
        inLang(Lang.PT_PT) {
            assertEquals("Troço · 90", CarNavUiMapper.radarUi(RadarAlert(SpeedCameraKind.TRAMO, 300.0, 90, false), s, format).title)
        }
    }
}
