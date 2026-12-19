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
        private val NAV_PREFIXES = listOf(
            "llevame a", "llevame al", "llevame hasta", "lleveme a", "ir a", "ir al", "vamos a", "vamos al",
            "navega a", "navega al", "navegar a", "navegar al", "como llego a", "como llegar a", "como llegar al",
            "ruta a", "ruta al", "quiero ir a", "quiero ir al",
        )
        private val TRAILING = listOf(
            "mas cercana", "mas cercano", "mas cerca", "cerca de mi", "cerca de aqui", "por aqui", "cerca",
            "abierta", "abierto", "abiertas", "abiertos", "ahora",
        )
        private val ARTICLES = listOf("la ", "el ", "los ", "las ", "una ", "un ", "mi ")

        /** Palabras de categoría (en minúsculas y sin tildes) → categoría de búsqueda por cercanía. */
        private val CATEGORY_WORDS: Map<String, SearchCategory> = buildMap {
            listOf("gasolinera", "gasolineras", "gasolina", "estacion de servicio").forEach { put(it, SearchCategory.GASOLINA) }
            listOf("farmacia", "farmacias", "farmacia de guardia").forEach { put(it, SearchCategory.FARMACIAS) }
            listOf("supermercado", "supermercados", "super", "supers").forEach { put(it, SearchCategory.SUPER) }
            listOf("parking", "aparcamiento", "aparcar", "donde aparcar").forEach { put(it, SearchCategory.APARCAR) }
            listOf("cafe", "cafes", "cafeteria", "cafeterias", "bar", "bares").forEach { put(it, SearchCategory.CAFES) }
            listOf("restaurante", "restaurantes", "comer", "donde comer").forEach { put(it, SearchCategory.COMER) }
            listOf("hospital", "hospitales", "urgencias", "centro de salud", "medico").forEach { put(it, SearchCategory.SALUD) }
            listOf("playa", "playas").forEach { put(it, SearchCategory.PLAYAS) }
        }

        fun parse(spoken: String): CarVoiceQuery {
            val original = spoken.trim().trimEnd('.', '?', '!').trim()
            if (original.isEmpty()) return CarVoiceQuery("", null)
            val plain = fold(original)
            var start = 0
            var end = original.length
            NAV_PREFIXES.sortedByDescending { it.length }.firstOrNull { plain.startsWith("$it ") || plain == it }?.let {
                start = minOf(it.length + 1, original.length)
            }
            var changed = true
            while (changed) {
                changed = false
                val tail = fold(original.substring(start, end))
                TRAILING.firstOrNull { tail.endsWith(" $it") }?.let { end -= it.length + 1; changed = true }
            }
            var query = original.substring(start, end).trim()
            ARTICLES.firstOrNull { fold(query).startsWith(it) && query.length > it.length }?.let { query = query.substring(it.length) }
            val clean = query.trim()
            return CarVoiceQuery(clean, CATEGORY_WORDS[fold(clean)])
        }

        /** Minúsculas y sin tildes, con el mismo número de caracteres que el original (las posiciones se reutilizan). */
        private fun fold(text: String): String =
            text.lowercase().map { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first() }.joinToString("")
    }
}
