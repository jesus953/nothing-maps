package com.nothingmaps.feature.search.data

import com.nothingmaps.core.i18n.Lang
import com.nothingmaps.core.model.LatLng
import com.nothingmaps.core.model.PlaceKind
import java.text.Normalizer

/** Texto sin tildes, en minúsculas y con espacios simples: así «Farmacia» y «farmácia  » comparan igual. */
internal fun normalizeText(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

/**
 * Palabra genérica de categoría («iglesia», «farmacia», «bar»…) con la etiqueta OSM para pedirle a Photon solo
 * lugares de ese tipo (`osm_tag`) y las parejas `key=value` que cuentan como acierto al revisar los resultados.
 */
internal class CategoryQuery(val osmTag: String, val word: String, private val accepted: List<Pair<String, String>>) {
    fun accepts(key: String?, value: String?): Boolean = accepted.any { (k, v) -> k == key && v == value }
}

/** Localidad que menciona la consulta, con el nombre normalizado y un punto central para sesgar la búsqueda. */
internal data class Locality(val name: String, val position: LatLng)

/** Lo mínimo de un resultado que necesita el análisis (para probarlo sin red). */
internal data class ResultFacts(
    val kind: PlaceKind,
    val name: String,
    val position: LatLng,
    /** `city`, `district`… del resultado: nombres de localidad a los que pertenece. */
    val localities: List<String>,
)

internal class SearchQueryAnalysis(rawQuery: String, private val lang: Lang = Lang.current) {
    private val stopWords: Set<String> = STOP_WORDS + EXTRA_STOP_WORDS[lang].orEmpty()
    val normalized: String = normalizeText(rawQuery)
    val tokens: List<String> = normalized.split(' ').filter { it.isNotEmpty() }

    /** Direcciones («calle mayor 5», «avenida del mar»): no se busca localidad ni se penalizan las calles. */
    val looksLikeStreet: Boolean = tokens.firstOrNull().let { it in STREET_WORDS || it in EXTRA_STREET_WORDS[lang].orEmpty() }

    /** Categoría genérica si TODO el texto es una palabra de categoría («iglesia», «cajero automático»). */
    fun categoryOf(text: String): CategoryQuery? = categoryWords(lang)[normalizeText(text)]

    /**
     * Localidad que menciona la consulta (primera o última palabra, o las dos primeras/últimas) y que coincide con
     * `city`/`district` de los propios resultados o con una localidad/barrio devuelto. Sin petición extra: Photon
     * ya trae esos campos. La posición es la de la propia localidad si vino como resultado, o el centro de los
     * resultados que pertenecen a ella.
     */
    fun findLocality(results: List<ResultFacts>): Locality? {
        if (tokens.size < 2 || looksLikeStreet) return null
        for (candidate in localityCandidates()) {
            val matching = results.filter { r -> r.localities.any { matches(it, candidate) } }
            if (matching.isEmpty()) continue
            val own = results.firstOrNull {
                (it.kind == PlaceKind.LOCALIDAD || it.kind == PlaceKind.BARRIO) && normalizeText(it.name) == candidate
            }
            val position = own?.position ?: LatLng(
                matching.map { it.position.lat }.average(),
                matching.map { it.position.lon }.average(),
            )
            return Locality(candidate, position)
        }
        return null
    }

    /** Consulta sin las palabras de la localidad y sin conectores colgando («puerta de toledo» → «puerta»). */
    fun withoutLocality(locality: Locality): String {
        val words = locality.name.split(' ')
        val rest = when {
            tokens.takeLast(words.size) == words -> tokens.dropLast(words.size)
            tokens.take(words.size) == words -> tokens.drop(words.size)
            else -> tokens
        }.dropLastWhile { it in stopWords }.dropWhile { it in stopWords }
        return rest.joinToString(" ")
    }

    private fun localityCandidates(): List<String> {
        val out = mutableListOf<String>()
        fun add(words: List<String>) {
            if (words.isEmpty() || words.size >= tokens.size) return
            val text = words.joinToString(" ")
            if (words.size == 1 && (text.length < 3 || text in stopWords)) return
            if (words.all { it in stopWords }) return
            if (text !in out) out += text
        }
        add(tokens.takeLast(2)); add(tokens.takeLast(1)); add(tokens.take(2)); add(tokens.take(1))
        return out
    }

    private fun matches(field: String, candidate: String): Boolean {
        val f = normalizeText(field)
        return f == candidate || f.startsWith("$candidate ")
    }

    companion object {
        private val STOP_WORDS = setOf("de", "del", "la", "el", "los", "las", "en", "y", "a", "al", "por", "cerca")
        private val STREET_WORDS = setOf(
            "calle", "c", "avenida", "avda", "av", "plaza", "pza", "paseo", "camino", "carretera", "ctra", "ronda",
            "travesia", "urbanizacion", "urb", "rambla", "glorieta", "pasaje",
        )

        // Con la interfaz en inglés o portugués se suman estas palabras a las de siempre (en español, nada más).
        private val EXTRA_STOP_WORDS: Map<Lang, Set<String>> = run {
            val pt = setOf("do", "da", "dos", "das", "em", "no", "na", "nos", "nas", "o", "os", "as", "e", "ao", "perto")
            mapOf(Lang.EN to setOf("the", "of", "in", "at", "near", "and"), Lang.PT to pt, Lang.PT_PT to pt)
        }
        private val EXTRA_STREET_WORDS: Map<Lang, Set<String>> = run {
            val pt = setOf("rua", "r", "avenida", "av", "praca", "largo", "travessa", "estrada", "rodovia", "alameda", "beco", "calcada")
            mapOf(Lang.PT to pt, Lang.PT_PT to pt)
        }

        private fun cat(
            osmTag: String,
            word: String,
            words: List<String>,
            vararg extra: Pair<String, String>,
        ): List<Pair<String, CategoryQuery>> {
            val (k, v) = osmTag.split(':')
            val query = CategoryQuery(osmTag, word, listOf(k to v) + extra.toList())
            return words.map { normalizeText(it) to query }
        }

        /** Palabras genéricas habituales → etiqueta OSM. Singular y plural; solo coincidencia de texto completo. */
        val CATEGORY_WORDS: Map<String, CategoryQuery> = buildList {
            addAll(cat("amenity:place_of_worship", "iglesia", listOf("iglesia", "iglesias", "parroquia", "parroquias", "ermita", "ermitas", "capilla", "capillas", "catedral", "mezquita"), "building" to "church", "building" to "chapel"))
            addAll(cat("amenity:pharmacy", "farmacia", listOf("farmacia", "farmacias")))
            addAll(cat("amenity:fuel", "gasolinera", listOf("gasolinera", "gasolineras", "gasolina", "estacion de servicio")))
            addAll(cat("amenity:bar", "bar", listOf("bar", "bares", "pub", "pubs", "tapas"), "amenity" to "pub"))
            addAll(cat("amenity:cafe", "cafeteria", listOf("cafeteria", "cafeterias", "cafe", "cafes")))
            addAll(cat("amenity:restaurant", "restaurante", listOf("restaurante", "restaurantes", "comer")))
            addAll(cat("amenity:fast_food", "comida rapida", listOf("comida rapida", "hamburgueseria")))
            addAll(cat("amenity:ice_cream", "heladeria", listOf("heladeria", "heladerias", "helados")))
            addAll(cat("shop:supermarket", "supermercado", listOf("supermercado", "supermercados", "super")))
            addAll(cat("amenity:bank", "banco", listOf("banco", "bancos")))
            addAll(cat("amenity:atm", "cajero", listOf("cajero", "cajeros", "cajero automatico", "cajeros automaticos")))
            addAll(cat("tourism:hotel", "hotel", listOf("hotel", "hoteles", "hostal", "hostales", "alojamiento", "pension"), "tourism" to "hostel", "tourism" to "guest_house"))
            addAll(cat("shop:bakery", "panaderia", listOf("panaderia", "panaderias", "panadero", "pan")))
            addAll(cat("shop:hardware", "ferreteria", listOf("ferreteria", "ferreterias")))
            addAll(cat("shop:hairdresser", "peluqueria", listOf("peluqueria", "peluquerias")))
            addAll(cat("shop:butcher", "carniceria", listOf("carniceria", "carnicerias")))
            addAll(cat("shop:greengrocer", "fruteria", listOf("fruteria", "fruterias")))
            addAll(cat("shop:clothes", "ropa", listOf("tienda de ropa", "ropa")))
            addAll(cat("shop:tobacco", "estanco", listOf("estanco", "estancos")))
            addAll(cat("shop:optician", "optica", listOf("optica", "opticas")))
            addAll(cat("amenity:post_office", "correos", listOf("correos", "oficina de correos")))
            addAll(cat("amenity:hospital", "hospital", listOf("hospital", "hospitales", "clinica", "urgencias"), "amenity" to "clinic"))
            addAll(cat("amenity:townhall", "ayuntamiento", listOf("ayuntamiento", "ayuntamientos")))
            addAll(cat("tourism:museum", "museo", listOf("museo", "museos")))
            addAll(cat("historic:castle", "castillo", listOf("castillo", "castillos"), "building" to "castle"))
            addAll(cat("tourism:viewpoint", "mirador", listOf("mirador", "miradores")))
            addAll(cat("natural:beach", "playa", listOf("playa", "playas"), "leisure" to "beach_resort"))
            addAll(cat("amenity:parking", "aparcamiento", listOf("parking", "parkings", "aparcamiento", "aparcamientos", "aparcar")))
            addAll(cat("amenity:school", "colegio", listOf("colegio", "colegios", "escuela", "instituto")))
            addAll(cat("leisure:park", "parque", listOf("parque", "parques")))
            addAll(cat("leisure:fitness_centre", "gimnasio", listOf("gimnasio", "gimnasios")))
            addAll(cat("amenity:cinema", "cine", listOf("cine", "cines")))
            addAll(cat("amenity:library", "biblioteca", listOf("biblioteca", "bibliotecas")))
            addAll(cat("historic:monument", "monumento", listOf("monumento", "monumentos", "atraccion", "atracciones"), "historic" to "memorial", "tourism" to "attraction"))
        }.toMap()

        /** Lo mismo en inglés: [CategoryQuery.word] es la palabra que se manda a Photon con el `osm_tag`. */
        private val EN_CATEGORY_WORDS: Map<String, CategoryQuery> = buildList {
            addAll(cat("amenity:place_of_worship", "church", listOf("church", "churches", "chapel", "chapels", "cathedral", "mosque", "parish"), "building" to "church", "building" to "chapel"))
            addAll(cat("amenity:pharmacy", "pharmacy", listOf("pharmacy", "pharmacies", "drugstore", "chemist")))
            addAll(cat("amenity:fuel", "gas station", listOf("gas station", "gas stations", "petrol station", "petrol stations", "gas", "petrol", "fuel", "service station")))
            addAll(cat("amenity:bar", "bar", listOf("bar", "bars", "pub", "pubs"), "amenity" to "pub"))
            addAll(cat("amenity:cafe", "cafe", listOf("cafe", "cafes", "coffee shop", "coffee shops", "coffee")))
            addAll(cat("amenity:restaurant", "restaurant", listOf("restaurant", "restaurants", "food")))
            addAll(cat("amenity:fast_food", "fast food", listOf("fast food", "burger", "burgers")))
            addAll(cat("amenity:ice_cream", "ice cream", listOf("ice cream", "ice cream shop", "gelato")))
            addAll(cat("shop:supermarket", "supermarket", listOf("supermarket", "supermarkets", "grocery store", "grocery", "groceries")))
            addAll(cat("amenity:bank", "bank", listOf("bank", "banks")))
            addAll(cat("amenity:atm", "atm", listOf("atm", "atms", "cash machine", "cashpoint")))
            addAll(cat("tourism:hotel", "hotel", listOf("hotel", "hotels", "hostel", "hostels", "motel", "accommodation", "guest house"), "tourism" to "hostel", "tourism" to "guest_house"))
            addAll(cat("shop:bakery", "bakery", listOf("bakery", "bakeries", "bread")))
            addAll(cat("shop:hardware", "hardware store", listOf("hardware store", "hardware")))
            addAll(cat("shop:hairdresser", "hairdresser", listOf("hairdresser", "hairdressers", "hair salon", "barber", "barbershop")))
            addAll(cat("shop:butcher", "butcher", listOf("butcher", "butchers", "butcher shop")))
            addAll(cat("shop:greengrocer", "greengrocer", listOf("greengrocer", "fruit shop")))
            addAll(cat("shop:clothes", "clothes", listOf("clothes", "clothing store", "clothes shop")))
            addAll(cat("shop:tobacco", "tobacco shop", listOf("tobacco shop", "tobacconist")))
            addAll(cat("shop:optician", "optician", listOf("optician", "opticians")))
            addAll(cat("amenity:post_office", "post office", listOf("post office", "post offices")))
            addAll(cat("amenity:hospital", "hospital", listOf("hospital", "hospitals", "clinic", "emergency room"), "amenity" to "clinic"))
            addAll(cat("amenity:townhall", "town hall", listOf("town hall", "city hall")))
            addAll(cat("tourism:museum", "museum", listOf("museum", "museums")))
            addAll(cat("historic:castle", "castle", listOf("castle", "castles"), "building" to "castle"))
            addAll(cat("tourism:viewpoint", "viewpoint", listOf("viewpoint", "viewpoints", "lookout")))
            addAll(cat("natural:beach", "beach", listOf("beach", "beaches"), "leisure" to "beach_resort"))
            addAll(cat("amenity:parking", "parking", listOf("parking", "car park", "parking lot")))
            addAll(cat("amenity:school", "school", listOf("school", "schools")))
            addAll(cat("leisure:park", "park", listOf("park", "parks")))
            addAll(cat("leisure:fitness_centre", "gym", listOf("gym", "gyms", "fitness center")))
            addAll(cat("amenity:cinema", "cinema", listOf("cinema", "cinemas", "movie theater", "movies")))
            addAll(cat("amenity:library", "library", listOf("library", "libraries")))
            addAll(cat("historic:monument", "monument", listOf("monument", "monuments", "attraction", "attractions", "landmark"), "historic" to "memorial", "tourism" to "attraction"))
        }.toMap()

        /** Y en portugués (Brasil y Portugal). */
        private val PT_CATEGORY_WORDS: Map<String, CategoryQuery> = buildList {
            addAll(cat("amenity:place_of_worship", "igreja", listOf("igreja", "igrejas", "paroquia", "capela", "capelas", "catedral", "mesquita"), "building" to "church", "building" to "chapel"))
            addAll(cat("amenity:pharmacy", "farmacia", listOf("farmacia", "farmacias", "drogaria")))
            addAll(cat("amenity:fuel", "posto de gasolina", listOf("posto de gasolina", "postos de gasolina", "posto de combustivel", "bomba de gasolina", "gasolina", "combustivel")))
            addAll(cat("amenity:bar", "bar", listOf("bar", "bares", "pub", "boteco", "tasca"), "amenity" to "pub"))
            addAll(cat("amenity:cafe", "cafe", listOf("cafe", "cafes", "cafeteria", "pastelaria")))
            addAll(cat("amenity:restaurant", "restaurante", listOf("restaurante", "restaurantes", "comer", "comida")))
            addAll(cat("amenity:fast_food", "fast food", listOf("fast food", "lanchonete", "hamburgueria")))
            addAll(cat("amenity:ice_cream", "sorveteria", listOf("sorveteria", "sorvete", "gelataria", "gelado")))
            addAll(cat("shop:supermarket", "supermercado", listOf("supermercado", "supermercados", "mercado", "hipermercado")))
            addAll(cat("amenity:bank", "banco", listOf("banco", "bancos")))
            addAll(cat("amenity:atm", "caixa eletronico", listOf("caixa eletronico", "caixas eletronicos", "multibanco", "caixa multibanco")))
            addAll(cat("tourism:hotel", "hotel", listOf("hotel", "hoteis", "hostel", "pousada", "alojamento", "pensao"), "tourism" to "hostel", "tourism" to "guest_house"))
            addAll(cat("shop:bakery", "padaria", listOf("padaria", "padarias", "pao")))
            addAll(cat("shop:hardware", "ferragens", listOf("loja de ferragens", "ferragens")))
            addAll(cat("shop:hairdresser", "cabeleireiro", listOf("cabeleireiro", "cabeleireiros", "barbearia")))
            addAll(cat("shop:butcher", "acougue", listOf("acougue", "acougues", "talho", "talhos")))
            addAll(cat("shop:greengrocer", "hortifruti", listOf("hortifruti", "frutaria", "quitanda")))
            addAll(cat("shop:clothes", "roupa", listOf("loja de roupa", "roupa", "roupas")))
            addAll(cat("shop:tobacco", "tabacaria", listOf("tabacaria", "tabacarias")))
            addAll(cat("shop:optician", "otica", listOf("otica", "oticas", "optica", "opticas")))
            addAll(cat("amenity:post_office", "correios", listOf("correios", "correio", "agencia dos correios", "ctt")))
            addAll(cat("amenity:hospital", "hospital", listOf("hospital", "hospitais", "clinica", "urgencia", "pronto socorro"), "amenity" to "clinic"))
            addAll(cat("amenity:townhall", "prefeitura", listOf("prefeitura", "camara municipal")))
            addAll(cat("tourism:museum", "museu", listOf("museu", "museus")))
            addAll(cat("historic:castle", "castelo", listOf("castelo", "castelos"), "building" to "castle"))
            addAll(cat("tourism:viewpoint", "miradouro", listOf("mirante", "miradouro", "miradouros")))
            addAll(cat("natural:beach", "praia", listOf("praia", "praias"), "leisure" to "beach_resort"))
            addAll(cat("amenity:parking", "estacionamento", listOf("estacionamento", "estacionamentos", "estacionar", "parque de estacionamento")))
            addAll(cat("amenity:school", "escola", listOf("escola", "escolas", "colegio")))
            addAll(cat("leisure:park", "parque", listOf("parque", "parques")))
            addAll(cat("leisure:fitness_centre", "academia", listOf("academia", "academias", "ginasio", "ginasios")))
            addAll(cat("amenity:cinema", "cinema", listOf("cinema", "cinemas")))
            addAll(cat("amenity:library", "biblioteca", listOf("biblioteca", "bibliotecas")))
            addAll(cat("historic:monument", "monumento", listOf("monumento", "monumentos", "atracao", "atracoes"), "historic" to "memorial", "tourism" to "attraction"))
        }.toMap()

        /** Español siempre; con la interfaz en inglés o portugués, también esas (en un choque manda el español). */
        private val BY_LANG: Map<Lang, Map<String, CategoryQuery>> = mapOf(
            Lang.ES to CATEGORY_WORDS,
            Lang.EN to EN_CATEGORY_WORDS + CATEGORY_WORDS,
            Lang.PT to PT_CATEGORY_WORDS + CATEGORY_WORDS,
            Lang.PT_PT to PT_CATEGORY_WORDS + CATEGORY_WORDS,
        )

        fun categoryWords(lang: Lang = Lang.current): Map<String, CategoryQuery> = BY_LANG.getValue(lang)
    }
}
