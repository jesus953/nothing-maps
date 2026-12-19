package com.nothingmaps.feature.auto.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.content.ContextCompat
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.ui.icons.DotMatrixBitmaps
import com.nothingmaps.core.ui.icons.NIcons
import com.nothingmaps.core.ui.theme.NColors

/**
 * `CarIcon` de Android Auto (T9.4, D-35, plan-auto.md §7.6/§8/§3):
 * - **Maniobra**: matriz de puntos rasterizada con [DotMatrixBitmaps], **sin tinte** (los dos
 *   colores de §3 ya están pintados en el propio bitmap: `g95`/`g25`).
 * - **Acciones** (`NIcons`, D-20): vector tintado `g95`.
 * - **Aviso**: `NIcons.aviso` tintado `amarillo` (D-33).
 *
 * `CarIcon` no impone un tamaño de píxel obligatorio: envuelve un `IconCompat` y es el host quien
 * lo escala. Para que el icono de maniobra no se vea pixelado en la tarjeta de navegación ni en la
 * del siguiente paso se genera a partir de los dos tamaños que el brief §7.6 ya fija para este
 * mismo componente (68 dp tarjeta de maniobra, 48 dp listas/siguiente paso), llevados a la
 * densidad más alta de las cinco cubetas estándar de Android (xxxhdpi, ×4) para que quede nítido
 * en cualquier pantalla del coche; no hay una cifra de "densidades para `CarIcon`" fijada por la
 * Car App Library más allá de eso.
 *
 * Cada `CarIcon` (de maniobra o tintado) se cachea la primera vez que se pide: no se regenera el
 * bitmap ni se reconstruye el `CarIcon` en llamadas posteriores con la misma clave.
 */
object CarIcons {

    /** Tarjeta donde se usa el icono de maniobra (brief §7.6: 68 dp / 48 dp). */
    enum class ManeuverIconSlot(val dp: Int) {
        MANEUVER_CARD(68),
        NEXT_STEP(48),
    }

    /** Densidad más alta de las cubetas estándar de Android (xxxhdpi) para un bitmap nítido. */
    private const val DENSITY_SCALE = 4f

    private val maneuverCache = mutableMapOf<Pair<ManeuverKind, ManeuverIconSlot>, CarIcon>()
    private val tintedCache = mutableMapOf<Pair<Int, Int>, CarIcon>()

    /** `CarIcon` de la maniobra [kind] para la tarjeta [slot], sin tinte. Cacheado. */
    fun maneuverIcon(kind: ManeuverKind, slot: ManeuverIconSlot): CarIcon {
        val key = kind to slot
        return maneuverCache.getOrPut(key) {
            val bitmap = DotMatrixBitmaps.render(kind, sizePxFor(slot))
            CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
        }
    }

    /** `CarIcon` de un icono de `NIcons` tintado `g95` (acciones normales). Cacheado. */
    fun actionIcon(context: Context, resId: Int): CarIcon = tintedIcon(context, resId, NColors.g95.toArgb())

    /** `CarIcon` de aviso: `NIcons.aviso` tintado `amarillo` (D-33). Cacheado. */
    fun warningIcon(context: Context): CarIcon = tintedIcon(context, NIcons.aviso, NColors.amarillo.toArgb())

    /** Solo para tests: número de `CarIcon` cacheados en cada tabla. */
    internal fun cacheSizesForTest(): Pair<Int, Int> = maneuverCache.size to tintedCache.size

    private fun tintedIcon(context: Context, resId: Int, tintArgb: Int): CarIcon {
        val key = resId to tintArgb
        return tintedCache.getOrPut(key) {
            // Rasterizado aquí y no `createWithResource`: el host carga el recurso por su cuenta y algunos vectores
            // (solo trazo) le salían como la «montaña» de imagen rota (DHU, 8-oct). Como bitmap se ven siempre.
            CarIcon.Builder(IconCompat.createWithBitmap(rasterize(context, resId)))
                .setTint(CarColor.createCustom(tintArgb, tintArgb))
                .build()
        }
    }

    /** Vector de 24 dp a bitmap blanco de 96 px (xxxhdpi, [DENSITY_SCALE]); el tinte lo pone el `CarIcon`. */
    private fun rasterize(context: Context, resId: Int): Bitmap {
        val size = kotlin.math.round(ACTION_DP * DENSITY_SCALE).toInt()
        val drawable = requireNotNull(ContextCompat.getDrawable(context, resId)).mutate()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private const val ACTION_DP = 24f

    private fun sizePxFor(slot: ManeuverIconSlot): Int = kotlin.math.round(slot.dp * DENSITY_SCALE).toInt()
}
