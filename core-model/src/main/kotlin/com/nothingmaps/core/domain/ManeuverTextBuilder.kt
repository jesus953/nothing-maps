package com.nothingmaps.core.domain

import com.nothingmaps.core.model.ManeuverKind

/**
 * Construye las frases de maniobra en espanol natural (brief SS9.7). Los textos son propios: nunca se usa
 * el `instruction` de Valhalla (D-10).
 */
class ManeuverTextBuilder {

    fun instruction(
        kind: ManeuverKind,
        street: String?,
        exit: Int?,
        isStart: Boolean,
        isSteps: Boolean,
        toward: String?,
    ): String {
        if (isStart) return if (street != null) "Sal por $street" else "Sal"
        if (kind == ManeuverKind.LLEGADA) return "Has llegado"
        if (isSteps) return "Sube las escaleras"
        return when (kind) {
            ManeuverKind.RECTO -> if (street != null) "Continúa recto por $street" else "Continúa recto"
            ManeuverKind.DERECHA -> turnPhrase("Gira a la derecha", "el", street)
            ManeuverKind.IZQUIERDA -> turnPhrase("Gira a la izquierda", "el", street)
            ManeuverKind.LEVE_DERECHA -> haciaPhrase("Gira ligeramente a la derecha", toward ?: street)
            ManeuverKind.LEVE_IZQUIERDA -> haciaPhrase("Gira ligeramente a la izquierda", toward ?: street)
            ManeuverKind.CAMBIO_SENTIDO -> if (street != null) "Cambia de sentido en $street" else "Cambia de sentido"
            ManeuverKind.ROTONDA -> rotondaPhrase(exit, toward)
            ManeuverKind.LLEGADA -> "Has llegado"
        }
    }

    /** «Gira a la derecha por X» o, si X es una senda/pista/camino, «Gira a la derecha y toma el X». */
    private fun turnPhrase(prefix: String, article: String, street: String?): String {
        if (street == null) return prefix
        return if (isPathName(street)) "$prefix y toma $article $street" else "$prefix por $street"
    }

    /** «Gira ligeramente a la derecha hacia X». */
    private fun haciaPhrase(prefix: String, toward: String?): String =
        if (toward != null) "$prefix hacia $toward" else prefix

    /** «En la rotonda, toma la 2.ª salida hacia X». */
    private fun rotondaPhrase(exit: Int?, toward: String?): String {
        val salida = if (exit != null) "la ${ordinalFemenino(exit)} salida" else "una salida"
        val base = "En la rotonda, toma $salida"
        return if (toward != null) "$base hacia $toward" else base
    }

    private fun ordinalFemenino(n: Int): String = "$n.ª"

    private fun isPathName(street: String): Boolean = PATH_PREFIXES.any { street.startsWith(it, ignoreCase = true) }

    private companion object {
        val PATH_PREFIXES = listOf("Sendero", "Pista", "Camino", "Vereda")
    }
}
