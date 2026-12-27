package com.nothingmaps.core.domain

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.ManeuverKind

/**
 * Construye las frases de maniobra en espanol natural (brief SS9.7). Los textos son propios: nunca se usa
 * el `instruction` de Valhalla (D-10). Sigue [Lang.current]: inglés y portugués (Brasil/Portugal) tienen sus propios
 * patrones de frase; el español sale exactamente igual que siempre.
 */
class ManeuverTextBuilder {

    fun instruction(
        kind: ManeuverKind,
        street: String?,
        exit: Int?,
        isStart: Boolean,
        isSteps: Boolean,
        toward: String?,
    ): String = when (Lang.current) {
        Lang.ES -> spanish(kind, street, exit, isStart, isSteps, toward)
        Lang.EN -> english(kind, street, exit, isStart, isSteps, toward)
        Lang.PT -> portuguese(kind, street, exit, isStart, isSteps, toward, portugal = false)
        Lang.PT_PT -> portuguese(kind, street, exit, isStart, isSteps, toward, portugal = true)
    }

    private fun spanish(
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

    /** «Turn right onto X», «At the roundabout, take the 2nd exit toward X». */
    private fun english(
        kind: ManeuverKind,
        street: String?,
        exit: Int?,
        isStart: Boolean,
        isSteps: Boolean,
        toward: String?,
    ): String {
        if (isStart) return if (street != null) "Head out on $street" else "Head out"
        if (kind == ManeuverKind.LLEGADA) return "You have arrived"
        if (isSteps) return "Take the stairs"
        return when (kind) {
            ManeuverKind.RECTO -> phrase("Continue straight", "on", street)
            ManeuverKind.DERECHA -> phrase("Turn right", "onto", street)
            ManeuverKind.IZQUIERDA -> phrase("Turn left", "onto", street)
            ManeuverKind.LEVE_DERECHA -> phrase("Bear right", "toward", toward ?: street)
            ManeuverKind.LEVE_IZQUIERDA -> phrase("Bear left", "toward", toward ?: street)
            ManeuverKind.CAMBIO_SENTIDO -> phrase("Make a U-turn", "on", street)
            ManeuverKind.ROTONDA -> {
                val salida = if (exit != null) "the ${englishOrdinal(exit)} exit" else "an exit"
                phrase("At the roundabout, take $salida", "toward", toward)
            }
            ManeuverKind.LLEGADA -> "You have arrived"
        }
    }

    /**
     * Brasil: «Vire à direita em X», «Na rotatória, pegue a 2ª saída em direção a X» (você).
     * Los enlaces son «em»/«por» y no «na»/«pela»: no se sabe el género del nombre de la calle.
     * Portugal: «Vira à direita para X», «Na rotunda, sai na 2.ª saída em direção a X» (tu).
     */
    private fun portuguese(
        kind: ManeuverKind,
        street: String?,
        exit: Int?,
        isStart: Boolean,
        isSteps: Boolean,
        toward: String?,
        portugal: Boolean,
    ): String {
        val pt = portugal
        if (isStart) return phrase(if (pt) "Segue" else "Siga", "por", street)
        if (kind == ManeuverKind.LLEGADA) return if (pt) "Chegaste" else "Você chegou"
        if (isSteps) return if (pt) "Sobe as escadas" else "Suba as escadas"
        val onto = if (pt) "para" else "em"
        return when (kind) {
            ManeuverKind.RECTO -> phrase(if (pt) "Segue em frente" else "Siga em frente", "por", street)
            ManeuverKind.DERECHA -> phrase(if (pt) "Vira à direita" else "Vire à direita", onto, street)
            ManeuverKind.IZQUIERDA -> phrase(if (pt) "Vira à esquerda" else "Vire à esquerda", onto, street)
            ManeuverKind.LEVE_DERECHA ->
                phrase(if (pt) "Vira ligeiramente à direita" else "Mantenha-se à direita", "em direção a", toward ?: street)
            ManeuverKind.LEVE_IZQUIERDA ->
                phrase(if (pt) "Vira ligeiramente à esquerda" else "Mantenha-se à esquerda", "em direção a", toward ?: street)
            ManeuverKind.CAMBIO_SENTIDO -> phrase(if (pt) "Inverte a marcha" else "Faça o retorno", "em", street)
            ManeuverKind.ROTONDA -> {
                val base = if (pt) {
                    if (exit != null) "Na rotunda, sai na $exit.ª saída" else "Na rotunda, sai numa das saídas"
                } else {
                    if (exit != null) "Na rotatória, pegue a ${exit}ª saída" else "Na rotatória, pegue uma saída"
                }
                phrase(base, "em direção a", toward)
            }
            ManeuverKind.LLEGADA -> if (pt) "Chegaste" else "Você chegou"
        }
    }

    /** «[prefix] [link] [target]» o solo [prefix] si no hay [target]. */
    private fun phrase(prefix: String, link: String, target: String?): String =
        if (target != null) "$prefix $link $target" else prefix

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

    /** 1st, 2nd, 3rd, 4th… 11th, 12th, 13th… 21st, 22nd. */
    private fun englishOrdinal(n: Int): String {
        val suffix = when {
            n % 100 in 11..13 -> "th"
            n % 10 == 1 -> "st"
            n % 10 == 2 -> "nd"
            n % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$n$suffix"
    }

    private fun isPathName(street: String): Boolean = PATH_PREFIXES.any { street.startsWith(it, ignoreCase = true) }

    private companion object {
        val PATH_PREFIXES = listOf("Sendero", "Pista", "Camino", "Vereda")
    }
}
