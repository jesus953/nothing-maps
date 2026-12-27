package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.model.SearchCategory
import java.text.Normalizer

/**
 * Lo dicho, limpio para buscar («gasolinera más cercana» → texto «gasolinera» + categoría GASOLINA). Duplica un
 * subconjunto de `feature-search/voice/VoiceCommand.kt`: `:feature-auto` no puede depender de `:feature-search`
 * (D-19). Sin «llévame a casa/al trabajo»: el coche todavía no tiene Casa/Trabajo en `CarDeps` (D-49, opcional
 * G.15), así que esa frase se busca igual que cualquier otra (sale «casa»/«trabajo» como texto, sin resultados
 * útiles) hasta que exista esa tarea.
 */
data class CarVoiceQuery(val text: String, val category: SearchCategory?) {
    companion object {
        // Las palabras (español siempre; inglés o portugués según la interfaz) están en [CarVoiceVocabulary].

        fun parse(spoken: String): CarVoiceQuery {
            val original = spoken.trim().trimEnd('.', '?', '!').trim()
            if (original.isEmpty()) return CarVoiceQuery("", null)
            val plain = fold(original)
            var start = 0
            var end = original.length
            CarVoiceVocabulary.navPrefixes().sortedByDescending { it.length }.firstOrNull { plain.startsWith("$it ") || plain == it }?.let {
                start = minOf(it.length + 1, original.length)
            }
            // Delante de lo buscado («the nearest gas station»): solo hay en inglés y portugués.
            val leading = CarVoiceVocabulary.leading().sortedByDescending { it.length }
            var advanced = true
            while (advanced) {
                advanced = false
                val head = fold(original.substring(start))
                leading.firstOrNull { head.startsWith("$it ") }?.let { start += it.length + 1; advanced = true }
            }
            val trailing = CarVoiceVocabulary.trailing()
            var changed = true
            while (changed) {
                changed = false
                val tail = fold(original.substring(start, end))
                trailing.firstOrNull { tail.endsWith(" $it") }?.let { end -= it.length + 1; changed = true }
            }
            var query = original.substring(start, end).trim()
            CarVoiceVocabulary.articles().firstOrNull { fold(query).startsWith(it) && query.length > it.length }?.let { query = query.substring(it.length) }
            val clean = query.trim()
            return CarVoiceQuery(clean, CarVoiceVocabulary.categories()[fold(clean)])
        }

        /** Minúsculas y sin tildes, con el mismo número de caracteres que el original (las posiciones se reutilizan). */
        private fun fold(text: String): String =
            text.lowercase().map { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first() }.joinToString("")
    }
}
