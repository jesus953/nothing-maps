package com.nothingmaps.core.domain.saved

import java.text.Normalizer
import java.util.Locale

/**
 * Coincidencia de texto sin tildes ni mayúsculas, por palabras (D-42/§9.2): búsqueda local de guardados y
 * marcadores propios («cafe» encuentra «Café Plaza»; «mayor» encuentra «Plaza Mayor»).
 */
object TextMatch {
    private val marks = Regex("\\p{Mn}+")
    private val whitespace = Regex("\\s+")

    fun normalize(s: String): String {
        val withoutAccents = Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "")
        return withoutAccents.lowercase(Locale.ROOT).trim()
    }

    /** true si alguna palabra de [text] (normalizada) empieza por [query] (normalizada), como el buscador de
     *  Google Maps: «cafe» encuentra «Café Plaza», pero «ayor» no encuentra «Plaza Mayor». Una [query] en
     *  blanco coincide con todo (campo de búsqueda vacío). */
    fun matches(text: String, query: String): Boolean {
        val q = normalize(query)
        if (q.isBlank()) return true
        return normalize(text).split(whitespace).any { it.startsWith(q) }
    }
}
