package com.nothingmaps.core.domain

import com.nothingmaps.core.model.Maneuver
import com.nothingmaps.core.model.ManeuverKind

/**
 * Fusiona maniobras separadas por un tramo menor que [minM] con la anterior (brief SS9.7: "Tramos < 25 m se
 * fusionan con el anterior"): se descarta la maniobra siguiente y su distancia/duracion se suma a la anterior,
 * que conserva su tipo, texto y punto. La llegada nunca se fusiona (hay que poder anunciarla).
 */
object ManeuverMerger {
    fun merge(m: List<Maneuver>, minM: Double = 25.0): List<Maneuver> {
        if (m.size <= 1) return m
        val result = mutableListOf<Maneuver>()
        var i = 0
        while (i < m.size) {
            var current = m[i]
            var next = i + 1
            while (next < m.size && current.distanceM < minM && m[next].kind != ManeuverKind.LLEGADA) {
                val absorbed = m[next]
                current = current.copy(
                    distanceM = current.distanceM + absorbed.distanceM,
                    durationS = current.durationS + absorbed.durationS,
                )
                next++
            }
            result.add(current)
            i = next
        }
        return result
    }
}
