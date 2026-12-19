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
        private val NAV_PREFIXES = listOf(
            "llevame a", "llevame al", "llevame hasta", "lleveme a", "ir a", "ir al", "vamos a", "vamos al", "navega a",
            "navega al", "navegar a", "navegar al", "como llego a", "como llegar a", "como llegar al", "ruta a", "ruta al",
            "quiero ir a", "quiero ir al",
        )
        private val TRAILING = listOf(
            "mas cercana", "mas cercano", "mas cerca", "cerca de mi", "cerca de aqui", "por aqui", "cerca", "abierta",
            "abierto", "abiertas", "abiertos", "ahora",
        )
        private val ARTICLES = listOf("la ", "el ", "los ", "las ", "una ", "un ", "mi ")
        private val HOME = setOf("casa", "mi casa", "a casa")
        private val WORK = setOf("trabajo", "el trabajo", "mi trabajo", "al trabajo", "curro", "el curro")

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

        /** «Gasolinera» (ya limpia de «más cercana») → [SearchCategory.GASOLINA]; un nombre propio → null. */
        fun categoryOf(query: String): SearchCategory? = CATEGORY_WORDS[fold(query.trim())]

        fun parse(spoken: String): VoiceCommand {
            val original = spoken.trim().trimEnd('.', '?', '!').trim()
            if (original.isEmpty()) return Search("")
            val plain = fold(original)
            // Se trabaja sobre el texto plano para reconocer frases, pero lo que se busca conserva tildes y mayúsculas.
            var start = 0
            var end = original.length
            NAV_PREFIXES.sortedByDescending { it.length }.firstOrNull { plain.startsWith("$it ") || plain == it }?.let {
                start = minOf(it.length + 1, original.length)
            }
            val target = fold(original.substring(start))
            if (target in HOME || plain in HOME) return Home
            if (target in WORK || plain in WORK) return Work
            var changed = true
            while (changed) {
                changed = false
                val tail = fold(original.substring(start, end))
                TRAILING.firstOrNull { tail.endsWith(" $it") }?.let { end -= it.length + 1; changed = true }
            }
            var query = original.substring(start, end).trim()
            ARTICLES.firstOrNull { fold(query).startsWith(it) && query.length > it.length }?.let { query = query.substring(it.length) }
            return Search(query.trim())
        }

        /** Minúsculas y sin tildes, con el mismo número de caracteres que el original (las posiciones se reutilizan). */
        private fun fold(text: String): String =
            text.lowercase().map { c -> Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first() }.joinToString("")
    }
}
