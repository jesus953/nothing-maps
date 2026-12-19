package com.nothingmaps.core.map.surface

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nothingmaps.core.model.ManeuverKind
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.unit.Dp
import com.nothingmaps.core.ui.components.composite.car.CAR_CARD_MIN_WIDTH
import com.nothingmaps.core.ui.components.composite.car.CAR_SEARCH_WIDTH
import com.nothingmaps.core.ui.components.composite.car.CarListEntry
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.nothingmaps.core.ui.components.composite.car.CarSearchCard
import com.nothingmaps.core.ui.components.composite.car.CarVoiceCard
import com.nothingmaps.core.ui.components.composite.car.CarVoicePhase
import kotlinx.coroutines.flow.StateFlow
import com.nothingmaps.core.ui.components.composite.car.CAR_CARD_WIDTH
import com.nothingmaps.core.ui.components.composite.car.CarNavPanel
import com.nothingmaps.core.ui.components.composite.car.CarTripSummaryCard
import com.nothingmaps.core.ui.components.composite.car.CarRouteCard
import com.nothingmaps.core.ui.components.composite.car.CarRouteCardOption
import com.nothingmaps.core.ui.theme.NothingTheme

/**
 * Tarjeta propia pintada en la superficie del coche, arriba a la izquierda (petición del cliente, DHU 8-oct: las
 * tarjetas de Android Auto no admiten nuestro estilo, así que la pantalla usa una plantilla de solo mapa y la tarjeta
 * la pintamos nosotros, como la píldora del radar). Los toques llegan por `SurfaceCallback.onClick` y
 * [SurfaceMapHost.click] los reenvía a la tarjeta.
 */
sealed interface SurfacePanel {
    /** Vista previa de rutas ([CarRouteCard]). */
    data class RoutePreview(
        val title: String,
        val options: List<CarRouteCardOption>,
        val selected: Int,
        val loading: Boolean,
        val loadingLabel: String,
        val startLabel: String,
        val onBack: () -> Unit,
        val onSelect: (Int) -> Unit,
        val onStart: () -> Unit,
        val countdownStartMs: Long? = null,
        val countdownMs: Long = 0,
    ) : SurfacePanel

    /** Navegación ([CarNavPanel]): maniobra, «LUEGO», llegada, salir y voz. */
    data class Navigation(
        val kind: ManeuverKind,
        val distanceText: String,
        val streetName: String?,
        val nextKind: ManeuverKind?,
        val nextStreetName: String?,
        val recalculating: Boolean,
        val arrivalTime: String,
        val summary: String,
        val voiceMuted: Boolean,
        val onClose: () -> Unit,
        val onVoice: () -> Unit,
        /** Para las tarjetas de la skin Minimapa: «Luego a la derecha», minutos y kilómetros que quedan. */
        val nextLabel: String = "",
        val remainingMin: String = "",
        val remainingKm: String = "",
        val arrivalLabel: String = "",
        val minLabel: String = "",
        val kmLabel: String = "",
    ) : SurfacePanel

    /** Buscar ([CarSearchCard]): campo que abre el teclado, micro y lista por secciones que se arrastra. */
    data class Search(
        val query: String,
        val hint: String,
        val entries: List<CarListEntry>,
        val loading: Boolean,
        val message: String?,
        val loadingLabel: String,
        val onBack: () -> Unit,
        val onType: () -> Unit,
        val onMic: () -> Unit,
        val onPick: (String) -> Unit,
    ) : SurfacePanel

    /** Búsqueda por voz ([CarVoiceCard]); [level] va aparte, en vivo, para no repintar la escena a cada lectura. */
    data class Voice(
        val phase: CarVoicePhase,
        val section: String,
        val text: String,
        val level: StateFlow<Float>,
        val entries: List<CarListEntry.Item>,
        val micLabel: String,
        val retryLabel: String,
        val onBack: () -> Unit,
        val onMic: () -> Unit,
        val onPick: (String) -> Unit,
    ) : SurfacePanel

    /** Resumen al llegar ([CarTripSummaryCard]). */
    data class TripSummary(
        val title: String,
        val sectionLabel: String,
        val stats: List<Pair<String, String>>,
        val closeLabel: String,
        val onClose: () -> Unit,
    ) : SurfacePanel
}

/**
 * Tarjetas de navegación de la skin Minimapa ([MinimapNavHud]) a superficie completa, encima del mapa. No tienen
 * nada que tocar, así que los toques del coche pasan de largo. Usa los dueños de ciclo de vida que
 * [SurfacePanelLayer] deja en la raíz: hay que crearla después.
 */
internal class SkinNavLayer(context: Context, root: ViewGroup, private val density: Float) {
    private val panel = mutableStateOf<SurfacePanel.Navigation?>(null)
    private val accent = mutableStateOf(0xFFFF5FAE.toInt())
    private val scale = mutableStateOf(1f)
    private val view = ComposeView(context)

    init {
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        view.setContent {
            val p = panel.value
            if (p != null) {
                com.nothingmaps.core.ui.components.composite.car.MinimapNavHud(
                    kind = p.kind,
                    distanceText = p.distanceText,
                    streetName = p.streetName,
                    nextKind = p.nextKind,
                    nextStreetName = p.nextStreetName,
                    nextLabel = p.nextLabel,
                    arrivalTime = p.arrivalTime,
                    arrivalLabel = p.arrivalLabel,
                    minutes = p.remainingMin,
                    minutesLabel = p.minLabel,
                    km = p.remainingKm,
                    kmLabel = p.kmLabel,
                    routeColor = androidx.compose.ui.graphics.Color(accent.value),
                    scale = scale.value,
                )
            }
        }
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        view.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            // Medidas del prototipo: píxeles lógicos de una pantalla de 1196 de ancho útil.
            if (r > l) scale.value = (r - l) / density / 1196f
        }
    }

    fun show(next: SurfacePanel.Navigation?) {
        panel.value = next
    }

    fun setAccent(argb: Int) {
        accent.value = argb
    }

    fun destroy() {
        panel.value = null
        view.disposeComposition()
    }
}

/**
 * La capa Compose de [SurfacePanel] dentro de la `Presentation` del coche. La `Presentation` no es una Activity: aquí
 * van el `LifecycleOwner` y el `SavedStateRegistryOwner` que Compose busca en el árbol de vistas.
 */
internal class SurfacePanelLayer(
    context: Context,
    root: ViewGroup,
    private val density: Float,
    /** La tarjeta ha cambiado de tamaño o de sitio (el velocímetro y la píldora se recolocan). */
    onLayout: () -> Unit,
) {

    private val owner = PanelOwner()
    private val panel = mutableStateOf<SurfacePanel?>(null)
    private val widthDp = mutableStateOf(CAR_CARD_WIDTH.value)
    private val searchWidthDp = mutableStateOf(CAR_SEARCH_WIDTH.value)
    private val maxHeightDp = mutableStateOf(Float.NaN)
    private val listState = LazyListState()
    private val view = ComposeView(context)

    init {
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        view.setContent {
            NothingTheme {
                val width = widthDp.value.dp
                when (val p = panel.value) {
                    is SurfacePanel.RoutePreview -> CarRouteCard(
                        title = p.title,
                        options = p.options,
                        selected = p.selected,
                        loading = p.loading,
                        loadingLabel = p.loadingLabel,
                        startLabel = p.startLabel,
                        onBack = p.onBack,
                        onSelect = p.onSelect,
                        onStart = p.onStart,
                        countdownStartMs = p.countdownStartMs,
                        countdownMs = p.countdownMs,
                        width = width,
                    )
                    is SurfacePanel.Navigation -> CarNavPanel(
                        kind = p.kind,
                        distanceText = p.distanceText,
                        streetName = p.streetName,
                        nextKind = p.nextKind,
                        nextStreetName = p.nextStreetName,
                        recalculating = p.recalculating,
                        arrivalTime = p.arrivalTime,
                        summary = p.summary,
                        voiceMuted = p.voiceMuted,
                        onClose = p.onClose,
                        onVoice = p.onVoice,
                        width = width,
                    )
                    is SurfacePanel.TripSummary -> CarTripSummaryCard(
                        title = p.title,
                        sectionLabel = p.sectionLabel,
                        stats = p.stats,
                        closeLabel = p.closeLabel,
                        onClose = p.onClose,
                        width = width,
                    )
                    is SurfacePanel.Search -> CarSearchCard(
                        query = p.query,
                        hint = p.hint,
                        entries = p.entries,
                        loading = p.loading,
                        message = p.message,
                        loadingLabel = p.loadingLabel,
                        onBack = p.onBack,
                        onType = p.onType,
                        onMic = p.onMic,
                        onPick = p.onPick,
                        width = searchWidthDp.value.dp,
                        maxHeight = maxHeightDp.value.takeUnless { it.isNaN() }?.dp ?: Dp.Unspecified,
                        listState = listState,
                    )
                    is SurfacePanel.Voice -> {
                        val level by p.level.collectAsState()
                        CarVoiceCard(
                            phase = p.phase,
                            section = p.section,
                            text = p.text,
                            level = level,
                            entries = p.entries,
                            micLabel = p.micLabel,
                            retryLabel = p.retryLabel,
                            onBack = p.onBack,
                            onMic = p.onMic,
                            onPick = p.onPick,
                            width = searchWidthDp.value.dp,
                            maxHeight = maxHeightDp.value.takeUnless { it.isNaN() }?.dp ?: Dp.Unspecified,
                            listState = listState,
                        )
                    }
                    null -> Unit
                }
            }
        }
        view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (l != ol || t != ot || r != or || b != ob) onLayout()
        }
        root.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START),
        )
    }

    fun show(next: SurfacePanel?) {
        // Lista nueva (otra búsqueda): de vuelta arriba.
        val previous = panel.value
        if (next is SurfacePanel.Search && (previous !is SurfacePanel.Search || previous.entries != next.entries)) {
            listState.requestScrollToItem(0)
        }
        panel.value = next
    }

    val hasList: Boolean get() = panel.value is SurfacePanel.Search || panel.value is SurfacePanel.Voice

    /** Arrastre vertical del coche sobre una lista (Buscar): la desplaza en vez de mover el mapa. */
    fun scroll(distanceYPx: Float): Boolean {
        if (!hasList) return false
        listState.dispatchRawDelta(distanceYPx)
        return true
    }

    /**
     * Esquina de la tarjeta: [marginPx] desde la izquierda y desde arriba de la superficie. Ancho: el 45 % de
     * [mapWidthPx] (el área visible), entre [CAR_CARD_MIN_WIDTH] (pantalla partida) y [CAR_CARD_WIDTH].
     */
    fun place(marginPx: Int, mapWidthPx: Int?, mapBottomPx: Int? = null) {
        if (mapWidthPx != null && mapWidthPx > 0) {
            widthDp.value = (mapWidthPx / density * WIDTH_SHARE).coerceIn(CAR_CARD_MIN_WIDTH.value, CAR_CARD_WIDTH.value)
            searchWidthDp.value = (mapWidthPx / density * SEARCH_WIDTH_SHARE).coerceIn(CAR_CARD_MIN_WIDTH.value, CAR_SEARCH_WIDTH.value)
        }
        if (mapBottomPx != null && mapBottomPx > marginPx) {
            maxHeightDp.value = (mapBottomPx - 2 * marginPx) / density
        }
        val lp = view.layoutParams as FrameLayout.LayoutParams
        if (lp.leftMargin == marginPx && lp.topMargin == marginPx) return
        lp.leftMargin = marginPx
        lp.topMargin = marginPx
        view.layoutParams = lp
    }

    /** Borde derecho de la tarjeta (px) si hay una; los encuadres dejan la ruta a su derecha. */
    fun rightEdgePx(marginPx: Int): Int? {
        if (panel.value == null) return null
        val w = view.width.takeIf { it > 0 } ?: (widthDp.value * density).toInt()
        return marginPx + w
    }

    /** Borde inferior de la tarjeta (px) si hay una y ya se ha medido. */
    fun bottomPx(): Int? = view.bottom.takeIf { panel.value != null && view.height > 0 }

    /** Toque del coche: si cae en la tarjeta se le manda como pulsación (abajo + arriba) y devuelve true. */
    fun click(xPx: Float, yPx: Float): Boolean {
        if (panel.value == null || view.width == 0) return false
        if (xPx < view.left || xPx > view.right || yPx < view.top || yPx > view.bottom) return false
        Log.i(TAG, "toque en la tarjeta ($xPx, $yPx) de [${view.left}, ${view.top} - ${view.right}, ${view.bottom}]")
        val x = xPx - view.left
        val y = yPx - view.top
        val t = SystemClock.uptimeMillis()
        for ((action, at) in listOf(MotionEvent.ACTION_DOWN to t, MotionEvent.ACTION_UP to t + TAP_MS)) {
            val event = MotionEvent.obtain(t, at, action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        return true
    }

    fun destroy() {
        panel.value = null
        view.disposeComposition()
        owner.destroy()
    }

    private class PanelOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

        init {
            savedState.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        const val TAP_MS = 40L
        const val TAG = "NothingCar"
        const val WIDTH_SHARE = 0.45f
        const val SEARCH_WIDTH_SHARE = 0.7f
    }
}
