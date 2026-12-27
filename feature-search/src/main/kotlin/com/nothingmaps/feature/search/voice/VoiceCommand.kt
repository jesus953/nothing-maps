package com.nothingmaps.feature.search.voice

import com.nothingmaps.core.model.SearchCategory
import java.text.Normalizer

/**
 * Lo que se ha dicho, interpretado (boceto F10-B): «llévame a casa» / «al trabajo» van directos al planificador; el resto
 * es una búsqueda con el texto limpio («gasolinera más cercana» → «gasolinera»; Photon ya ordena por cercanía).
 */
sealed interface VoiceCommand {
    data object Home : VoiceCommand
    data object Work : VoiceCommand
    data class Search(val query: String) : VoiceCommand

    companion object {
        // Las palabras (español siempre; inglés o portugués según la interfaz) están en [VoiceVocabulary].

        /** «Gasolinera» (ya limpia de «más cercana») → [SearchCategory.GASOLINA]; un nombre propio → null. */
        fun categoryOf(query: String): SearchCategory? = VoiceVocabulary.categories()[fold(query.trim())]

        fun parse(spoken: String): VoiceCommand {
            val original = spoken.trim().trimEnd('.', '?', '!').trim()
            if (original.isEmpty()) return Search("")
            val plain = fold(original)
            val home = VoiceVocabulary.home()
            val work = VoiceVocabulary.work()
            // Se trabaja sobre el texto plano para reconocer frases, pero lo que se busca conserva tildes y mayúsculas.
            var start = 0
            var end = original.length
            VoiceVocabulary.navPrefixes().sortedByDescending { it.length }.firstOrNull { plain.startsWith("$it ") || plain == it }?.let {
                start = minOf(it.length + 1, original.length)
            }
            val target = fold(original.substring(start))
            if (target in home || plain in home) return Home
            if (target in work || plain in work) return Work
            // Delante de lo buscado («the nearest gas station»): solo hay en inglés y portugués.
            val leading = VoiceVocabulary.leading().sortedByDescending { it.length }
            var advanced = true
            while (advanced) {
                advanced = false
                val head = fold(original.substring(start))
                leading.firstOrNull { head.startsWith("$it ") }?.let { start += it.length + 1; advanced = true }
            }
            val trailing = VoiceVocabulary.trailing()
            var changed = true
            while (changed) {
                changed = false
                val tail = fold(original.substring(start, end))
                trailing.firstOrNull { tail.endsWith(" $it") }?.let { end -= it.length + 1; changed = true }
            }
            var query = original.substring(start, end).trim()
            VoiceVocabulary.articles().firstOrNull { fold(query).startsWith(it) && query.length > it.length }?.let { query = query.substring(it.length) }
            return Search(query.trim())
        }

        /** Minúsculas y sin tildes, con el mismo número de caracteres que el original (las posiciones se reutilizan). */
        private fun fold(text: String): String =
            text.lowercase().map { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first() }.joinToString("")
    }
}
