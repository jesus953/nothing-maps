package com.nothingmaps.core.domain.saved

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.LatLng
import kotlin.test.Test
import kotlin.test.assertEquals

class CoordsFormatLangTest {

    @Test
    fun punto_decimal_en_ingles_coma_en_portugues() {
        try {
            Lang.forced = Lang.EN
            assertEquals("37.15240, −1.89450", CoordsFormat.format(LatLng(37.1524, -1.8945)))
            Lang.forced = Lang.PT
            assertEquals("37,15240, −1,89450", CoordsFormat.format(LatLng(37.1524, -1.8945)))
        } finally {
            Lang.forced = null
        }
    }
}
