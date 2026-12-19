package com.nothingmaps.feature.auto.icons

import androidx.car.app.testing.TestCarContext
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * `CarIcons` (T9.4, D-35): caché, colores solo de §3 y ausencia de tinte en el icono de maniobra.
 * `TestCarContext` de `androidx.car.app:app-testing` (D-39) sobre Robolectric. `sdk = [34]`, como
 * el resto de tests Robolectric del repo (D-14): con el SDK por defecto de esta `compileSdk`,
 * Robolectric intenta montar `ApplicationSharedMemory` con reflexión que el JDK 17 bloquea
 * (`IllegalAccessException` sobre `jdk.internal.access.SharedSecrets`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarIconsTest {

    private val context = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())

    @Test
    fun `el icono de maniobra no lleva tinte, los colores ya estan en el bitmap`() {
        val icon = CarIcons.maneuverIcon(ManeuverKind.RECTO, CarIcons.ManeuverIconSlot.MANEUVER_CARD)
        assertNull(icon.tint)
    }

    @Test
    fun `el mismo par maniobra y tarjeta reutiliza el CarIcon cacheado`() {
        val (maneuverBefore, _) = CarIcons.cacheSizesForTest()
        val a = CarIcons.maneuverIcon(ManeuverKind.ROTONDA, CarIcons.ManeuverIconSlot.NEXT_STEP)
        val b = CarIcons.maneuverIcon(ManeuverKind.ROTONDA, CarIcons.ManeuverIconSlot.NEXT_STEP)
        val (maneuverAfter, _) = CarIcons.cacheSizesForTest()
        assertSame(a, b, "no debería regenerarse: ya estaba en caché")
        assertEquals(maneuverBefore + 1, maneuverAfter, "una sola entrada nueva pese a pedirlo dos veces")
    }

    @Test
    fun `distinta maniobra o distinta tarjeta no comparten CarIcon`() {
        val cardIcon = CarIcons.maneuverIcon(ManeuverKind.IZQUIERDA, CarIcons.ManeuverIconSlot.MANEUVER_CARD)
        val listIcon = CarIcons.maneuverIcon(ManeuverKind.IZQUIERDA, CarIcons.ManeuverIconSlot.NEXT_STEP)
        val otherKind = CarIcons.maneuverIcon(ManeuverKind.DERECHA, CarIcons.ManeuverIconSlot.MANEUVER_CARD)
        assertNotSame(cardIcon, listIcon)
        assertNotSame(cardIcon, otherKind)
    }

    @Test
    fun `un icono de accion se tinta g95 y se cachea por recurso`() {
        val (_, tintedBefore) = CarIcons.cacheSizesForTest()
        val a = CarIcons.actionIcon(context, NIcons.buscar)
        val b = CarIcons.actionIcon(context, NIcons.buscar)
        val (_, tintedAfter) = CarIcons.cacheSizesForTest()
        assertSame(a, b)
        assertEquals(tintedBefore + 1, tintedAfter)
        val tint = requireNotNull(a.tint)
        assertEquals(NColors.g95.toArgb(), tint.color)
        assertEquals(NColors.g95.toArgb(), tint.colorDark)
    }

    @Test
    fun `el aviso se tinta en amarillo, no en g95`() {
        val warning = CarIcons.warningIcon(context)
        val tint = requireNotNull(warning.tint)
        assertEquals(NColors.amarillo.toArgb(), tint.color)
        assertTrue(tint.color != NColors.g95.toArgb())
    }
}
