package com.nothingmaps.feature.auto.voice

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.SearchCategory

/**
 * Palabras con las que [CarVoiceQuery] y `CarDestinationResolver` entienden lo dicho, en minúsculas y sin tildes. Copia
 * de `feature-search/voice/VoiceVocabulary.kt` (`:feature-auto` no puede depender de `:feature-search`, D-19): si se
 * cambia una, cambiar la otra. El español vale siempre; con la interfaz en inglés o portugués se añaden las de ese
 * idioma, que es también el del reconocedor. En español no se añade nada.
 */
internal object CarVoiceVocabulary {

    fun navPrefixes(lang: Lang = Lang.current): List<String> = ES_NAV_PREFIXES + extra(lang).navPrefixes
    fun leading(lang: Lang = Lang.current): List<String> = extra(lang).leading
    fun trailing(lang: Lang = Lang.current): List<String> = ES_TRAILING + extra(lang).trailing
    fun articles(lang: Lang = Lang.current): List<String> = ES_ARTICLES + extra(lang).articles
    /** Casa/Trabajo en inglés o portugués (en español los reconoce la expresión de `CarDestinationResolver`). */
    fun homeExtra(lang: Lang = Lang.current): Set<String> = extra(lang).home
    fun workExtra(lang: Lang = Lang.current): Set<String> = extra(lang).work

    /** Palabras de categoría → categoría de búsqueda por cercanía; en un choque manda el español. */
    fun categories(lang: Lang = Lang.current): Map<String, SearchCategory> = when (lang) {
        Lang.ES -> ES_CATEGORIES
        Lang.EN -> EN_CATEGORIES + ES_CATEGORIES
        Lang.PT, Lang.PT_PT -> PT_CATEGORIES + ES_CATEGORIES
    }

    private class Extra(
        val navPrefixes: List<String> = emptyList(),
        val leading: List<String> = emptyList(),
        val trailing: List<String> = emptyList(),
        val articles: List<String> = emptyList(),
        val home: Set<String> = emptySet(),
        val work: Set<String> = emptySet(),
    )

    private fun extra(lang: Lang): Extra = when (lang) {
        Lang.ES -> NONE
        Lang.EN -> EN
        Lang.PT, Lang.PT_PT -> PT
    }

    // ---- Español (lo de siempre) ----------------------------------------------------------------------------
    private val ES_NAV_PREFIXES = listOf(
        "llevame a", "llevame al", "llevame hasta", "lleveme a", "ir a", "ir al", "vamos a", "vamos al", "navega a",
        "navega al", "navegar a", "navegar al", "como llego a", "como llegar a", "como llegar al", "ruta a", "ruta al",
        "quiero ir a", "quiero ir al",
    )
    private val ES_TRAILING = listOf(
        "mas cercana", "mas cercano", "mas cerca", "cerca de mi", "cerca de aqui", "por aqui", "cerca", "abierta",
        "abierto", "abiertas", "abiertos", "ahora",
    )
    private val ES_ARTICLES = listOf("la ", "el ", "los ", "las ", "una ", "un ", "mi ")
    private val ES_CATEGORIES: Map<String, SearchCategory> = buildMap {
        listOf("gasolinera", "gasolineras", "gasolina", "estacion de servicio").forEach { put(it, SearchCategory.GASOLINA) }
        listOf("farmacia", "farmacias", "farmacia de guardia").forEach { put(it, SearchCategory.FARMACIAS) }
        listOf("supermercado", "supermercados", "super", "supers").forEach { put(it, SearchCategory.SUPER) }
        listOf("parking", "aparcamiento", "aparcar", "donde aparcar").forEach { put(it, SearchCategory.APARCAR) }
        listOf("cafe", "cafes", "cafeteria", "cafeterias", "bar", "bares").forEach { put(it, SearchCategory.CAFES) }
        listOf("restaurante", "restaurantes", "comer", "donde comer").forEach { put(it, SearchCategory.COMER) }
        listOf("hospital", "hospitales", "urgencias", "centro de salud", "medico").forEach { put(it, SearchCategory.SALUD) }
        listOf("playa", "playas").forEach { put(it, SearchCategory.PLAYAS) }
    }

    private val NONE = Extra()

    // ---- Inglés ---------------------------------------------------------------------------------------------
    private val EN = Extra(
        navPrefixes = listOf(
            "take me to", "bring me to", "get me to", "navigate to", "directions to", "get directions to", "drive to",
            "go to", "lets go to", "let's go to", "head to", "route to", "i want to go to", "how do i get to",
        ),
        leading = listOf(
            "the nearest", "the closest", "nearest", "closest", "a nearby", "nearby", "find me", "find", "search for",
            "look for", "show me",
        ),
        trailing = listOf(
            "near me", "nearby", "near here", "around here", "close by", "close to me", "closest to me", "open now",
            "that's open", "thats open", "that is open", "open", "now", "please",
        ),
        articles = listOf("the ", "an ", "a ", "my "),
        home = setOf(
            "home", "my home", "my house", "take me home", "go home", "navigate home", "drive home", "head home",
            "get me home", "directions home", "lets go home", "let's go home", "back home", "go back home",
        ),
        work = setOf("work", "my work", "the office", "my office", "office", "my job", "drive to work", "head to work"),
    )
    private val EN_CATEGORIES: Map<String, SearchCategory> = buildMap {
        listOf(
            "gas station", "gas stations", "gas", "petrol station", "petrol stations", "petrol", "fuel", "fuel station",
            "service station", "filling station",
        ).forEach { put(it, SearchCategory.GASOLINA) }
        listOf("pharmacy", "pharmacies", "drugstore", "drug store", "chemist", "chemists").forEach { put(it, SearchCategory.FARMACIAS) }
        listOf("supermarket", "supermarkets", "grocery store", "grocery", "groceries").forEach { put(it, SearchCategory.SUPER) }
        listOf("parking", "parking lot", "car park", "parking garage", "where to park", "somewhere to park").forEach { put(it, SearchCategory.APARCAR) }
        listOf("cafe", "cafes", "coffee", "coffee shop", "coffee shops", "bar", "bars", "pub", "pubs").forEach { put(it, SearchCategory.CAFES) }
        listOf("restaurant", "restaurants", "food", "where to eat", "somewhere to eat", "something to eat").forEach { put(it, SearchCategory.COMER) }
        listOf(
            "hospital", "hospitals", "emergency room", "er", "a&e", "doctor", "health center", "health centre", "clinic",
        ).forEach { put(it, SearchCategory.SALUD) }
        listOf("beach", "beaches").forEach { put(it, SearchCategory.PLAYAS) }
    }

    // ---- Portugués (Brasil y Portugal) ----------------------------------------------------------------------
    private val PT = Extra(
        navPrefixes = listOf(
            "leve-me para", "leve-me a", "leve-me ao", "leve-me ate", "leve me para", "me leve para", "me leve a",
            "me leve ao", "me leve pra", "me leve ate", "me leva para", "me leva pra", "me leva ate", "leva-me para",
            "leva-me a", "leva-me ao", "leva-me ate", "leva me para", "leva me a", "ir para", "ir pra", "ir ao", "ir ate",
            "vamos para", "vamos pra", "vamos ao", "navegar para", "navegar ate", "navegue para", "navegue ate",
            "navega para", "navega ate", "como chego a", "como chego ao", "como chegar a", "como chegar ao", "rota para",
            "rota ate", "quero ir para", "quero ir pra", "quero ir ao", "quero ir a",
        ),
        leading = listOf("procurar", "procura", "encontrar", "encontra"),
        trailing = listOf(
            "mais proximo", "mais proxima", "mais proximos", "mais proximas", "mais perto", "perto de mim", "perto daqui",
            "aqui perto", "por aqui", "perto", "aberta", "aberto", "abertas", "abertos", "agora", "por favor",
        ),
        articles = listOf("o ", "a ", "os ", "as ", "um ", "uma ", "meu ", "minha "),
        home = setOf("casa", "minha casa", "a minha casa", "para casa", "pra casa", "a casa"),
        work = setOf(
            "trabalho", "o trabalho", "meu trabalho", "o meu trabalho", "ao trabalho", "para o trabalho", "pro trabalho",
            "emprego", "o emprego", "escritorio", "o escritorio", "meu escritorio",
        ),
    )
    private val PT_CATEGORIES: Map<String, SearchCategory> = buildMap {
        listOf(
            "posto de gasolina", "postos de gasolina", "posto de combustivel", "bomba de gasolina", "bombas de gasolina",
            "gasolina", "combustivel",
        ).forEach { put(it, SearchCategory.GASOLINA) }
        listOf("farmacia", "farmacias", "farmacia de plantao", "farmacia de servico", "drogaria").forEach { put(it, SearchCategory.FARMACIAS) }
        listOf("supermercado", "supermercados", "mercado", "mercados", "hipermercado").forEach { put(it, SearchCategory.SUPER) }
        listOf(
            "estacionamento", "estacionamentos", "estacionar", "onde estacionar", "parque de estacionamento",
        ).forEach { put(it, SearchCategory.APARCAR) }
        listOf("cafe", "cafes", "cafeteria", "pastelaria", "bar", "bares").forEach { put(it, SearchCategory.CAFES) }
        listOf("restaurante", "restaurantes", "comer", "onde comer", "comida").forEach { put(it, SearchCategory.COMER) }
        listOf(
            "hospital", "hospitais", "urgencia", "urgencias", "pronto socorro", "pronto-socorro", "centro de saude",
            "posto de saude", "medico", "clinica",
        ).forEach { put(it, SearchCategory.SALUD) }
        listOf("praia", "praias").forEach { put(it, SearchCategory.PLAYAS) }
    }
}
