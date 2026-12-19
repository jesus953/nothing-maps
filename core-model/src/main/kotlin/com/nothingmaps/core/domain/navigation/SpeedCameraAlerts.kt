package com.nothingmaps.core.domain.navigation

import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.RadarAlert
import com.nothingmaps.core.model.RadarVoiceCue
import com.nothingmaps.core.model.Route
import com.nothingmaps.core.model.SpeedCamera
import com.nothingmaps.core.model.SpeedCameraKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Motor de avisos de radar (plan-radares-voz.md §2), puro y por ruta: se crea al empezar o recalcular con los radares
 * del entorno y se le llama en cada tick de navegación con lo recorrido, la velocidad y la hora.
 *
 * - Solo cuentan los radares a ≤ [corridorM] de la ruta; si el radar trae rumbo, ha de coincidir con el del tramo (±50°).
 * - **Sin avisos repetidos**: radares del mismo tipo a < [mergeM] uno de otro sobre la ruta son uno (las bases fusionadas
 *   aún pueden traer, p. ej., las dos calzadas de una autovía o un radar oficial y otro de OSM algo desplazado).
 * - Distancia de aviso según la velocidad: ≥ 90 km/h → 800 m; ≥ 50 → 500 m; menos → 300 m. Una frase por radar, y otra
 *   («levanta el pie») si a 150 m sigues por encima del límite.
 * - Tramo: al pasar el inicio se anuncia y se lleva la velocidad media hasta el fin, que también se anuncia.
 */
class SpeedCameraAlerts(
    route: Route,
    cameras: List<SpeedCamera>,
    private val corridorM: Double = 30.0,
    private val mergeM: Double = 150.0,
) {
    /** Radar puntual o tramo proyectado sobre la ruta: [offsetM] desde el inicio de la ruta (y [endOffsetM] del tramo). */
    data class OnRoute(val camera: SpeedCamera, val offsetM: Double, val endOffsetM: Double? = null, val limitKmh: Int?)

    private val limits = route.attributes?.segments.orEmpty()
    val points: List<OnRoute>
    val sections: List<OnRoute>

    private val announced = mutableSetOf<Int>()
    private val warnedOver = mutableSetOf<Int>()
    private var activeSection: Int? = null
    private var sectionEntryM = 0.0
    private var sectionEntryMs = 0L

    init {
        val geo = RouteGeometry(route.geometry)
        val pts = mutableListOf<OnRoute>()
        val secs = mutableListOf<OnRoute>()
        for (cam in cameras) {
            val p = geo.project(cam.position) ?: continue
            if (p.distanceM > corridorM) continue
            if (cam.kind == SpeedCameraKind.TRAMO) {
                val end = cam.end?.let { geo.project(it) } ?: continue
                if (end.distanceM > corridorM || end.offsetM <= p.offsetM) continue
                secs += OnRoute(cam, p.offsetM, end.offsetM, cam.limitKmh ?: limitAt(p.offsetM))
            } else {
                val b = cam.bearingDeg
                if (b != null && angleDiff(b.toDouble(), p.segmentBearing) > 50.0) continue
                pts += OnRoute(cam, p.offsetM, null, cam.limitKmh ?: limitAt(p.offsetM))
            }
        }
        points = dedupe(pts.sortedBy { it.offsetM })
        sections = secs.sortedBy { it.offsetM }.fold(mutableListOf()) { acc, s ->
            if (acc.none { abs(it.offsetM - s.offsetM) < mergeM * 2 }) acc += s
            acc
        }
    }

    /** Un radar de cada tipo por cada [mergeM] de ruta; si el que se queda no tiene límite y el descartado sí, lo hereda. */
    private fun dedupe(sorted: List<OnRoute>): List<OnRoute> {
        val out = mutableListOf<OnRoute>()
        for (p in sorted) {
            val i = out.indexOfLast { it.camera.kind == p.camera.kind && p.offsetM - it.offsetM < mergeM }
            if (i < 0) {
                out += p
            } else if (out[i].limitKmh == null && p.limitKmh != null) {
                out[i] = out[i].copy(limitKmh = p.limitKmh)
            }
        }
        return out
    }

    private fun limitAt(offsetM: Double): Int? =
        limits.firstOrNull { offsetM >= it.startM && offsetM < it.endM }?.speedLimitKmh

    data class Update(val alert: RadarAlert?, val cues: List<RadarVoiceCue>)

    fun update(traveledM: Double, speedKmh: Int?, nowMs: Long): Update {
        val cues = mutableListOf<RadarVoiceCue>()
        val speed = speedKmh ?: 0

        // Tramo: entrar, llevar la media y salir.
        val inside = sections.indexOfFirst { traveledM >= it.offsetM && traveledM < it.endOffsetM!! }
        if (inside >= 0 && activeSection != inside) {
            activeSection = inside
            sectionEntryM = traveledM
            sectionEntryMs = nowMs
            cues += RadarVoiceCue.SectionStart(sections[inside].limitKmh)
        } else if (inside < 0 && activeSection != null) {
            activeSection = null
            cues += RadarVoiceCue.SectionEnd
        }
        activeSection?.let { i ->
            val s = sections[i]
            val elapsedS = (nowMs - sectionEntryMs) / 1000.0
            val avg = if (elapsedS >= 5) ((traveledM - sectionEntryM) / elapsedS * 3.6).toInt() else speed
            val over = s.limitKmh != null && avg > s.limitKmh
            return Update(RadarAlert(SpeedCameraKind.TRAMO, s.endOffsetM!! - traveledM, s.limitKmh, over, inSection = true, sectionAverageKmh = avg), cues)
        }

        // Próximo radar puntual (o inicio de tramo) dentro de la distancia de aviso.
        val warnM = when {
            speed >= 90 -> 800.0
            speed >= 50 -> 500.0
            else -> 300.0
        }
        val nextPoint = points.withIndex().firstOrNull { it.value.offsetM - traveledM > -15.0 }
        val nextSection = sections.withIndex().firstOrNull { it.value.offsetM > traveledM }
        val candidate = listOfNotNull(
            nextPoint?.let { Triple(it.index, it.value, false) },
            nextSection?.let { Triple(SECTION_ID_BASE + it.index, it.value, true) },
        ).minByOrNull { it.second.offsetM } ?: return Update(null, cues)
        val (id, cam, isSection) = candidate
        val d = (cam.offsetM - traveledM).coerceAtLeast(0.0)
        if (d > warnM) return Update(null, cues)
        val kind = if (isSection) SpeedCameraKind.TRAMO else cam.camera.kind
        val over = cam.limitKmh != null && speed > cam.limitKmh
        if (announced.add(id)) {
            val bucket = when {
                d > 650 -> 800
                d > 400 -> 500
                else -> 300
            }
            // El inicio del tramo se anuncia al entrar (SectionStart); antes solo la píldora.
            if (!isSection) cues += RadarVoiceCue.Approaching(kind, bucket, cam.limitKmh)
        } else if (over && d <= 150.0 && warnedOver.add(id)) {
            cues += RadarVoiceCue.OverLimit
        }
        return Update(RadarAlert(kind, d, cam.limitKmh, over), cues)
    }

    private companion object {
        const val SECTION_ID_BASE = 1_000_000
    }
}

/** Proyección de puntos sobre la polilínea en metros locales (equirectangular por segmento: sobra para < 50 m). */
internal class RouteGeometry(private val pts: List<LatLng>) {
    data class Projection(val offsetM: Double, val distanceM: Double, val segmentBearing: Double)

    private val cum = DoubleArray(pts.size).also { c ->
        for (i in 1 until pts.size) c[i] = c[i - 1] + meters(pts[i - 1], pts[i])
    }

    fun project(p: LatLng): Projection? {
        if (pts.size < 2) return null
        var best: Projection? = null
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val kx = M_PER_DEG * cos(Math.toRadians(a.lat))
            val bx = (b.lon - a.lon) * kx
            val by = (b.lat - a.lat) * M_PER_DEG
            val px = (p.lon - a.lon) * kx
            val py = (p.lat - a.lat) * M_PER_DEG
            val len2 = bx * bx + by * by
            val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
            val dx = px - t * bx
            val dy = py - t * by
            val dist = sqrt(dx * dx + dy * dy)
            if (best == null || dist < best.distanceM) {
                val bearing = (Math.toDegrees(atan2(bx, by)) + 360.0) % 360.0
                best = Projection(cum[i] + t * sqrt(len2), dist, bearing)
            }
        }
        return best
    }

    companion object {
        const val M_PER_DEG = 111_320.0
        fun meters(a: LatLng, b: LatLng): Double {
            val kx = M_PER_DEG * cos(Math.toRadians((a.lat + b.lat) / 2))
            val dx = (b.lon - a.lon) * kx
            val dy = (b.lat - a.lat) * M_PER_DEG
            return sqrt(dx * dx + dy * dy)
        }
    }
}

internal fun angleDiff(a: Double, b: Double): Double {
    val d = abs(a - b) % 360.0
    return if (d > 180.0) 360.0 - d else d
}
