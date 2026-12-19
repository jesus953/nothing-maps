package com.nothingmaps.feature.auto.voice

import java.text.Normalizer

/**
 * La fila «más indicada» entre los resultados de una búsqueda por voz del coche (petición del cliente, 7-oct, ya
 * aplicada en el móvil por `feature-search/voice/VoicePick.kt`): la que más palabras de lo dicho tiene en el
 * nombre y, de desempate, en su categoría/localidad; a igualdad, la más cercana y luego la primera de la lista.
 * Duplica esa lógica porque `:feature-auto` no puede depender de `:feature-search` (D-19).
 */
object CarVoicePick {

    /**
     * [byDistance]: búsqueda de categoría («gasolinera más cercana»): la más cercana, sin mirar el nombre (coche
     * real 8-oct: elegía una «Gasolinera Repsol» lejana por llamarse así teniendo otra más cerca; el móvil ya va a
     * la primera de `searchCategory`).
     */
    fun bestIndex(query: String, rows: List<CarVoiceResultRow>, byDistance: Boolean = false): Int? {
        if (rows.isEmpty()) return null
        if (byDistance) return rows.withIndex().minByOrNull { it.value.distanceM ?: Double.MAX_VALUE }?.index
        val words = tokens(query)
        if (words.isEmpty()) return 0
        return rows.withIndex().maxWithOrNull(
            compareBy<IndexedValue<CarVoiceResultRow>> { score(words, tokens(it.value.title)) }
                .thenBy { score(words, tokens(listOfNotNull(it.value.categoryLabel, it.value.locality).joinToString(" "))) }
                .thenByDescending { it.value.distanceM ?: Double.MAX_VALUE }
                .thenByDescending { it.index },
        )?.index
    }

    /** Palabras de lo dicho presentes en [target] (o como prefijo: «torrecardenas» en «torrecardenas2»). */
    private fun score(words: Set<String>, target: Set<String>): Int =
        words.count { w -> target.any { it == w || it.startsWith(w) || (w.startsWith(it) && it.length >= 4) } }

    private fun tokens(text: String): Set<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9ñ]+"))
            .filter { it.length >= 2 && it !in STOPWORDS }
            .toSet()

    private val STOPWORDS = setOf("de", "del", "la", "el", "los", "las", "en", "y", "a", "al")
}
