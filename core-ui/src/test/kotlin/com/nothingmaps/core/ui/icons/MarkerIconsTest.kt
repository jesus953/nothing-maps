package com.nothingmaps.core.ui.icons

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.model.MarkerIcon
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `MarkerIcons` (D-45, §8, G.2): los 20 [MarkerIcon] tienen drawable (`ic_mk_<key>`, convertido
 * por `tools/icons_to_vd.py` desde `iconos/marcadores/<key>.svg`) y nombre (`strings_marcadores.xml`).
 */
@RunWith(RobolectricTestRunner::class)
class MarkerIconsTest {

    private val resources: Resources = ApplicationProvider.getApplicationContext<android.app.Application>().resources

    @Test
    fun `hay exactamente 20 iconos de marcador`() {
        assertEquals(20, MarkerIcon.entries.size)
    }

    @Test
    fun `cada MarkerIcon tiene un drawable ic_mk que resuelve`() {
        for (icon in MarkerIcon.entries) {
            val resId = MarkerIcons.drawable(icon)
            assertTrue(resId != 0, "${icon.key}: drawable sin resolver")
            // No lanza Resources.NotFoundException si el recurso existe de verdad.
            resources.getResourceName(resId)
            assertTrue(
                resources.getResourceEntryName(resId) == "ic_mk_${icon.key}",
                "${icon.key}: se esperaba el drawable ic_mk_${icon.key}, se encontró ${resources.getResourceEntryName(resId)}",
            )
        }
    }

    @Test
    fun `cada MarkerIcon tiene un nombre no vacio`() {
        for (icon in MarkerIcon.entries) {
            val stringId = MarkerIcons.label(icon)
            assertTrue(stringId != 0, "${icon.key}: string sin resolver")
            val name = resources.getString(stringId)
            assertFalse(name.isBlank(), "${icon.key}: nombre en blanco")
        }
    }

    @Test
    fun `los 20 drawables son distintos entre si`() {
        val ids = MarkerIcon.entries.map { MarkerIcons.drawable(it) }
        assertEquals(ids.size, ids.toSet().size, "hay MarkerIcon que comparten drawable")
    }

    @Test
    fun `los 20 nombres son distintos entre si`() {
        val names = MarkerIcon.entries.map { resources.getString(MarkerIcons.label(it)) }
        assertEquals(names.size, names.toSet().size, "hay MarkerIcon que comparten nombre")
    }
}
