package com.nothingmaps.core.i18n

import java.util.Locale

/**
 * Idioma de la interfaz para el código puro (sin Android): frases de maniobra, categorías de sitios, horarios, voz.
 * Las pantallas usan los recursos de Android (`values` = inglés, `values-es`, `values-pt`, `values-pt-rPT`) y esto
 * sigue la MISMA regla: español si el móvil está en español, portugués (Brasil o Portugal) si está en portugués e
 * inglés para todo lo demás. Se lee de [Locale.getDefault] cada vez, así que cambia con el idioma del sistema o con
 * el idioma por app de Android 13+ sin guardar estado.
 */
enum class Lang(val locale: Locale) {
    ES(Locale.forLanguageTag("es-ES")),
    EN(Locale.forLanguageTag("en-US")),
    PT(Locale.forLanguageTag("pt-BR")),
    PT_PT(Locale.forLanguageTag("pt-PT"));

    companion object {
        /** Solo para pruebas: fija el idioma sin tocar el del sistema. Dejarlo en `null` al acabar. */
        @Volatile
        var forced: Lang? = null

        val current: Lang get() = forced ?: of(Locale.getDefault())

        fun of(locale: Locale): Lang = when (locale.language) {
            "es" -> ES
            "pt" -> if (locale.country.isEmpty() || locale.country == "BR") PT else PT_PT
            else -> EN
        }
    }
}

/**
 * El texto del idioma en curso. [ptPt] solo hace falta cuando Portugal lo dice distinto que Brasil
 * («autocarro»/«ônibus», «ecrã»/«tela»); si no se da, vale [pt].
 */
fun tr(es: String, en: String, pt: String, ptPt: String = pt, lang: Lang = Lang.current): String = when (lang) {
    Lang.ES -> es
    Lang.EN -> en
    Lang.PT -> pt
    Lang.PT_PT -> ptPt
}
