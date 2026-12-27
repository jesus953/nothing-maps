package com.nothingmaps.feature.auto.navigation

import com.nothingmaps.core.domain.DistanceUnit
import com.nothingmaps.core.domain.DistanceValue
import com.nothingmaps.core.domain.FormatUseCase
import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.i18n.tr
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.NavPhase
import com.nothingmaps.core.model.NavigationSessionController
import com.nothingmaps.core.model.NavigationState
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.SpeedCameraKind
import com.nothingmaps.core.model.TravelMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * Un paso de la tarjeta de maniobra del coche: lo que necesitan `Step`/`Maneuver` de car-app (plan-auto.md §2.5/§2.6).
 * [cue] es el texto grande de la tarjeta (boceto radares-voz C: la vía, «A-334»; si no hay vía, la instrucción) y
 * [road] la vía; [afterM] es la longitud del tramo que sigue a la maniobra (para estimar el paso siguiente).
 */
data class CarStepUi(
    val index: Int,
    val kind: ManeuverKind,
    val exitNumber: Int?,
    val clockwise: Boolean,
    val cue: String,
    val road: String?,
    val afterM: Double,
)

/**
 * Aviso de radar listo para `AppManager.showAlert` (A1, boceto radares-voz C): «Radar fijo · 80» / «a 450 m · A-334»,
 * o dentro del tramo «Tramo · media 87 / 90» / «quedan 2,1 km · A-334».
 */
data class CarRadarUi(
    val kind: SpeedCameraKind,
    val title: String,
    val subtitle: String,
    val distanceM: Double,
    val inSection: Boolean,
    val overLimit: Boolean,
    /** Texto de la píldora del mapa, como la `RadarPill` del móvil: «Radar 80 · 450 m», «Tramo · media 78 / 80 · 2,1 km». */
    val pill: String = title,
    /** Barra de la píldora: 0 a [com.nothingmaps.core.domain.navigation.SpeedCameraAlerts] 800 m, 1 en el radar; null en un tramo. */
    val progress: Float? = null,
)

/** Estado de la pantalla de navegación del coche (plan-auto.md §2.5, `CarNavUiState`). */
data class CarNavUiState(
    val phase: NavPhase = NavPhase.INACTIVA,
    val mode: TravelMode = TravelMode.COCHE,
    /** Preparando (aún sin fix) o recalculando: `RoutingInfo.setLoading(true)` y `Trip.setLoading(true)`. */
    val loading: Boolean = true,
    val recalculating: Boolean = false,
    val arrived: Boolean = false,
    val step: CarStepUi? = null,
    val distanceToManeuverM: Double = 0.0,
    val distanceToManeuver: DistanceValue = DistanceValue(0.0, DistanceUnit.METROS),
    val next: CarStepUi? = null,
    val remainingM: Double = 0.0,
    val remaining: DistanceValue = DistanceValue(0.0, DistanceUnit.METROS),
    val remainingS: Double = 0.0,
    val etaEpochMs: Long = 0L,
    val destinationTitle: String = "",
    /** Vía por la que se va ahora (clúster/HUD: `Trip.setCurrentRoad`). */
    val currentRoad: String? = null,
    // Mapa (CarMapScene.Navigation): la ruta, lo recorrido y la flecha.
    val route: Route? = null,
    val traveledM: Double = 0.0,
    val position: LatLng? = null,
    val bearingDeg: Float? = null,
    val speedKmh: Int? = null,
    val speedLimitKmh: Int? = null,
    val radar: CarRadarUi? = null,
) {
    /**
     * Lo que obliga a repintar la plantilla en el acto (cambio de maniobra o de fase); el resto (distancias, ETA)
     * se repinta como mucho una vez por segundo (plan-auto.md §2.5).
     */
    val structureKey: List<Any?>
        get() = listOf(phase, loading, arrived, step?.index, step?.cue, next?.cue, route?.id)
}

sealed interface CarNavEvent {
    /** «Salir» de la tira de acciones. */
    data object Stop : CarNavEvent

    /** «Cerrar» en la pantalla de llegada. */
    data object CloseArrival : CarNavEvent
}

sealed interface CarNavEffect {
    /** La navegación terminó (Salir, Cerrar tras la llegada, parada desde el móvil o desde el coche): a Inicio. */
    data object Ended : CarNavEffect
}

/**
 * «ViewModel» de la navegación del coche (plan-auto.md §2.5; Kotlin puro + `StateFlow`, sin `androidx.car.app`):
 * sigue a `NavigationEngine.state` (el mismo motor singleton que el móvil, D-31) y al aviso de radar compartido.
 *
 * - **Llegada**: el estado de llegada se congela aunque el motor pase a INACTIVA (el finalizador de la sesión para el
 *   motor al llegar) hasta que el conductor toca «Cerrar».
 * - **Parada desde fuera** (móvil, notificación, `onStopNavigation` del coche): el motor pasa a INACTIVA → [CarNavEffect.Ended].
 * - Una sola salida por pantalla.
 */
class CarNavigationPresenter(
    private val engineState: StateFlow<NavigationState>,
    radar: Flow<RadarAlert?>,
    private val session: NavigationSessionController,
    scope: CoroutineScope,
    private val format: FormatUseCase = FormatUseCase(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(CarNavUiMapper.map(engineState.value, null, format, clock()))
    val state: StateFlow<CarNavUiState> = _state.asStateFlow()

    private val _effects = Channel<CarNavEffect>(Channel.BUFFERED)
    val effects: Flow<CarNavEffect> = _effects.receiveAsFlow()

    private var arrival: CarNavUiState? = null
    private var ended = false

    /** Ya ha emitido [CarNavEffect.Ended] (la pantalla se va): una navegación nueva necesita otra pantalla. */
    val isEnded: Boolean get() = ended

    init {
        scope.launch {
            combine(engineState, radar) { s, r -> s to r }.collect { (s, r) -> onEngine(s, r) }
        }
    }

    fun onEvent(event: CarNavEvent) {
        when (event) {
            CarNavEvent.Stop, CarNavEvent.CloseArrival -> {
                if (engineState.value.phase != NavPhase.INACTIVA) session.stop()
                end()
            }
        }
    }

    private fun onEngine(s: NavigationState, radar: RadarAlert?) {
        if (ended) return
        when {
            s.arrived -> {
                val frozen = CarNavUiMapper.map(s, null, format, clock())
                arrival = frozen
                _state.value = frozen
            }
            s.phase == NavPhase.INACTIVA -> if (arrival == null) end() // con la llegada en pantalla, espera a «Cerrar»
            else -> {
                // Otra navegación arrancada (desde el móvil) mientras se veía la llegada: se sigue con la nueva.
                arrival = null
                _state.value = CarNavUiMapper.map(s, radar, format, clock())
            }
        }
    }

    private fun end() {
        if (ended) return
        ended = true
        _effects.trySend(CarNavEffect.Ended)
    }
}

/** `NavigationState` → [CarNavUiState] (puro; lo comparten la pantalla y [CarTripMapper]). */
object CarNavUiMapper {

    fun map(s: NavigationState, radar: RadarAlert?, format: FormatUseCase, nowMs: Long): CarNavUiState {
        val route = s.route
        val maneuvers = route?.maneuvers.orEmpty()
        val arrived = s.arrived || s.phase == NavPhase.LLEGADA
        val current = s.currentManeuver
        val currentIdx = s.currentManeuverIndex
        val step = current?.let {
            CarStepUi(
                index = currentIdx,
                kind = it.kind,
                exitNumber = it.exitNumber,
                clockwise = it.roundaboutClockwise,
                cue = it.streetName?.takeIf(String::isNotBlank) ?: it.instruction,
                road = it.streetName,
                afterM = it.distanceM,
            )
        }
        val next = if (arrived) {
            null
        } else {
            s.nextManeuver?.let {
                CarStepUi(
                    index = currentIdx + 1,
                    kind = it.kind,
                    exitNumber = it.exitNumber,
                    clockwise = it.roundaboutClockwise,
                    cue = nextCue(it.kind, it.exitNumber, it.streetName, it.instruction, route?.destination?.name),
                    road = it.streetName,
                    afterM = it.distanceM,
                )
            }
        }
        val remainingS = s.remainingS.coerceAtLeast(0.0)
        return CarNavUiState(
            phase = s.phase,
            mode = s.mode,
            loading = !arrived && (s.phase == NavPhase.PREPARANDO || s.recalculating || current == null),
            recalculating = s.recalculating,
            arrived = arrived,
            step = step,
            distanceToManeuverM = s.distanceToManeuverM,
            distanceToManeuver = format.distanceValue(s.distanceToManeuverM.coerceAtLeast(0.0)),
            next = next,
            remainingM = s.remainingM,
            remaining = format.distanceValue(s.remainingM.coerceAtLeast(0.0)),
            remainingS = remainingS,
            etaEpochMs = s.etaEpochMs ?: (nowMs + Math.round(remainingS * 1000.0)),
            destinationTitle = route?.destination?.name.orEmpty(),
            currentRoad = maneuvers.getOrNull(currentIdx - 1)?.streetName?.takeIf(String::isNotBlank),
            route = route,
            traveledM = s.traveledM,
            position = s.position,
            bearingDeg = s.bearingDeg,
            speedKmh = s.speedKmh,
            speedLimitKmh = s.speedLimitKmh,
            radar = if (arrived) null else radar?.let { radarUi(it, s, format) },
        )
    }

    /**
     * «Luego …» del boceto: «Rotonda, 2.ª salida»; si no, la vía; si tampoco, la instrucción. La llegada dice
     * «Destino · Lidl» (con «Has llegado» bajo un giro a 1 km parecía que ya se había llegado; DHU 8-oct).
     */
    fun nextCue(kind: ManeuverKind, exitNumber: Int?, street: String?, instruction: String, destination: String? = null): String = when {
        kind == ManeuverKind.LLEGADA -> destination?.takeIf(String::isNotBlank)
            ?.let { tr(es = "Destino · $it", en = "Destination · $it", pt = "Destino · $it") }
            ?: tr(es = "Destino", en = "Destination", pt = "Destino")
        kind == ManeuverKind.ROTONDA && exitNumber != null && exitNumber >= 1 -> tr(
            es = "Rotonda, $exitNumber.ª salida",
            en = "Roundabout, ${ordinalEn(exitNumber)} exit",
            pt = "Rotatória, ${exitNumber}ª saída",
            ptPt = "Rotunda, $exitNumber.ª saída",
        )
        kind == ManeuverKind.ROTONDA -> tr(es = "Rotonda", en = "Roundabout", pt = "Rotatória", ptPt = "Rotunda")
        !street.isNullOrBlank() -> street
        else -> instruction
    }

    /** Textos del aviso de radar (boceto radares-voz C) con la vía donde está el radar. */
    fun radarUi(alert: RadarAlert, s: NavigationState, format: FormatUseCase): CarRadarUi {
        val d = format.distance(alert.distanceM.coerceAtLeast(0.0))
        val road = roadAt(s, if (alert.inSection) s.traveledM else s.traveledM + alert.distanceM)
        val limit = alert.limitKmh
        val words = RadarWords.current()
        val title = when {
            alert.inSection -> "${words.section} · ${words.average} ${alert.sectionAverageKmh ?: "—"}${limit?.let { " / $it" } ?: ""}"
            alert.kind == SpeedCameraKind.TRAMO -> "${words.section}${limit?.let { " · $it" } ?: ""}"
            alert.kind == SpeedCameraKind.SEMAFORO -> words.redLightCamera
            else -> "${words.fixedCamera}${limit?.let { " · $it" } ?: ""}"
        }
        val where = if (alert.inSection) words.left(d) else words.inDistance(d)
        val pill = when {
            alert.inSection -> "$title · $d"
            alert.kind == SpeedCameraKind.TRAMO -> "${words.section}${limit?.let { " $it" } ?: ""} · $d"
            alert.kind == SpeedCameraKind.SEMAFORO -> "${words.redLight} · $d"
            else -> "${words.camera}${limit?.let { " $it" } ?: ""} · $d"
        }
        return CarRadarUi(
            pill = pill,
            progress = if (alert.inSection) null else (1.0 - alert.distanceM / RADAR_BAR_M).toFloat().coerceIn(0f, 1f),
            kind = alert.kind,
            title = title,
            subtitle = listOfNotNull(where, road).joinToString(" · "),
            distanceM = alert.distanceM,
            inSection = alert.inSection,
            overLimit = alert.overLimit,
        )
    }

    /** Palabras del aviso de radar en el idioma de la interfaz (en español, las de siempre). */
    private class RadarWords(
        val section: String,
        val average: String,
        val redLightCamera: String,
        val fixedCamera: String,
        val redLight: String,
        val camera: String,
        val left: (String) -> String,
        val inDistance: (String) -> String,
    ) {
        companion object {
            fun current(): RadarWords = when (Lang.current) {
                Lang.ES -> RadarWords("Tramo", "media", "Radar de semáforo", "Radar fijo", "Semáforo", "Radar", { "quedan $it" }, { "a $it" })
                Lang.EN -> RadarWords("Section", "avg", "Red light camera", "Speed camera", "Red light", "Camera", { "$it left" }, { "in $it" })
                Lang.PT -> RadarWords("Trecho", "média", "Radar de semáforo", "Radar fixo", "Semáforo", "Radar", { "faltam $it" }, { "a $it" })
                Lang.PT_PT -> RadarWords("Troço", "média", "Radar de semáforo", "Radar fixo", "Semáforo", "Radar", { "faltam $it" }, { "a $it" })
            }
        }
    }

    /** 1st, 2nd, 3rd, 4th… 11th, 12th, 13th, 21st. */
    private fun ordinalEn(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
        return "$n$suffix"
    }

    /** La barra de la píldora empieza a llenarse a la distancia del primer aviso. */
    private const val RADAR_BAR_M = 800.0

    /** Vía en el punto [offsetM] de la ruta: la de la última maniobra antes de ese punto. */
    private fun roadAt(s: NavigationState, offsetM: Double): String? =
        s.route?.maneuvers?.lastOrNull { it.offsetM <= offsetM }?.streetName?.takeIf(String::isNotBlank)
}
