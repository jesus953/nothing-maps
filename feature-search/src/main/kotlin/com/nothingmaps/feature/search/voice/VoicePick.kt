package com.nothingmaps.feature.search.voice

import com.nothingmaps.feature.search.search.SuggestionUi
import java.text.Normalizer

/**
 * La opción «más indicada» tras una búsqueda por voz (petición del cliente, 7-oct): la que más palabras de lo dicho
 * tiene en el nombre (y, de desempate, en el subtítulo); a igualdad, la más cercana y luego la primera de la lista.
 * «centro comercial torrecárdenas» → «Centro Comercial Torrecárdenas» antes que una tienda o parada «Torrecárdenas».
 */
object VoicePick {

    fun best(query: String, suggestions: List<SuggestionUi>): SuggestionUi? {
        val words = tokens(query)
        if (suggestions.isEmpty()) return null
        if (words.isEmpty()) return suggestions.first()
        return suggestions.withIndex().maxWithOrNull(
            compareBy<IndexedValue<SuggestionUi>> { score(words, tokens(it.value.title)) }
                .thenBy { score(words, tokens(it.value.subtitle.orEmpty())) }
                .thenByDescending { it.value.distanceM ?: Double.MAX_VALUE }
                .thenByDescending { it.index },
        )?.value
    }

    /** Palabras de lo dicho presentes en [target] (o como prefijo: «torrecardenas» en «torrecardenas2»). */
    private fun score(words: Set<String>, target: Set<String>): Int =
        words.count { w -> target.any { it == w || it.startsWith(w) || w.startsWith(it) && it.length >= 4 } }

    private fun tokens(text: String): Set<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^a-z0-9ñ]+"))
            .filter { it.length >= 2 && it !in STOPWORDS }
            .toSet()

    private val STOPWORDS = setOf("de", "del", "la", "el", "los", "las", "en", "y", "a", "al")
}
