package com.nothingmaps.feature.search.data

import com.nothingmaps.core.domain.place.OsmPoi
import com.nothingmaps.core.model.Place
import com.nothingmaps.core.model.PlaceDetails
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.model.WheelchairAccess
import java.net.URLEncoder

/**
 * Etiquetas OSM de un elemento -> [PlaceDetails] para la ficha. Todo lo que no existe queda `null` (la ficha no
 * pinta filas vacías). Función pura: se prueba con etiquetas reales sin red.
 */
internal object OsmTagsMapper {

    /** Orden en que se mira qué es el elemento: lo comercial y de servicios manda sobre el edificio. */
    private val CATEGORY_KEYS = listOf(
        "shop", "amenity", "tourism", "historic", "man_made", "leisure", "office", "craft", "healthcare", "natural", "building",
    )

    fun toDetails(place: Place, tags: Map<String, String>): PlaceDetails {
        val historic = tags.containsKey("historic") || tags.containsKey("heritage")
        return PlaceDetails(
            place = place,
            openingHoursRaw = tags["opening_hours"]?.trim()?.takeIf { it.isNotEmpty() },
            phone = phone(tags),
            website = website(tags),
            elevationM = tags["ele"]?.substringBefore(' ')?.replace(',', '.')?.toDoubleOrNull()?.toInt(),
            highlight = if (historic) century(tags["start_date"]) else null,
            categoryLabel = categoryLabel(tags),
            address = address(tags),
            cuisine = cuisine(tags["cuisine"]),
            wheelchair = when (tags["wheelchair"]) {
                "yes" -> WheelchairAccess.SI
                "limited" -> WheelchairAccess.PARCIAL
                "no" -> WheelchairAccess.NO
                else -> null
            },
            description = (tags["description:es"] ?: tags["description"])?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_DESCRIPTION),
            wikipediaUrl = wikipediaUrl(tags["wikipedia"]),
        )
    }

    fun categoryLabel(tags: Map<String, String>): String? {
        if (tags["amenity"] == "place_of_worship") return worshipLabel(tags)
        for (key in CATEGORY_KEYS) {
            val value = tags[key] ?: continue
            if (key == "building" && value == "yes") continue
            val label = OsmPoi.labelFor(key, value, OsmPoi.categoryFor(key, value))
            // Sin traducción concreta no se inventa: «Lugar» no aporta nada a la ficha.
            if (label != OsmPoi.defaultLabel(PoiCategory.OTRO)) return label
        }
        return null
    }

    private fun worshipLabel(tags: Map<String, String>): String = when (tags["religion"]) {
        "muslim" -> "Mezquita"
        "jewish" -> "Sinagoga"
        "buddhist" -> "Templo budista"
        "hindu" -> "Templo hindú"
        else -> when (tags["building"]) {
            "chapel" -> "Ermita"
            "cathedral" -> "Catedral"
            "monastery" -> "Monasterio"
            else -> if (tags["religion"] == null || tags["religion"] == "christian") "Iglesia" else "Lugar de culto"
        }
    }

    /** Primer número de `phone`/`contact:phone`/`contact:mobile` (OSM separa con `;`). */
    fun phone(tags: Map<String, String>): String? {
        val raw = tags["phone"] ?: tags["contact:phone"] ?: tags["contact:mobile"] ?: tags["mobile"] ?: return null
        val first = raw.split(';', ',').first().trim()
        return first.takeIf { it.count(Char::isDigit) >= MIN_PHONE_DIGITS }
    }

    /** Solo `http`/`https` (nada de `javascript:` ni `tel:` en un enlace que se abre en el navegador). */
    fun website(tags: Map<String, String>): String? {
        val raw = (tags["website"] ?: tags["contact:website"] ?: tags["url"])?.split(';')?.first()?.trim() ?: return null
        if (raw.isEmpty()) return null
        // Esquema explícito (`javascript:`, `tel:`…) = dos puntos que no son un puerto; sin él se asume https.
        val explicitScheme = Regex("""^[A-Za-z][A-Za-z0-9+.-]*:(?!\d)""").containsMatchIn(raw)
        val withScheme = if (explicitScheme) raw else "https://$raw"
        val lower = withScheme.lowercase()
        return withScheme.takeIf { lower.startsWith("http://") || lower.startsWith("https://") }
    }

    /** «Calle Mayor, 12 · 28013 Madrid» con `addr:*`; `null` si no hay ni calle ni dirección completa. */
    fun address(tags: Map<String, String>): String? {
        tags["addr:full"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val street = tags["addr:street"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: tags["addr:place"]?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val number = tags["addr:housenumber"]?.trim()?.takeIf { it.isNotEmpty() }
        val line1 = if (number != null) "$street, $number" else street
        val city = listOfNotNull(
            tags["addr:postcode"]?.trim()?.takeIf { it.isNotEmpty() },
            tags["addr:city"]?.trim()?.takeIf { it.isNotEmpty() },
        ).joinToString(" ")
        return if (city.isNotEmpty()) "$line1 · $city" else line1
    }

    private val CUISINES = mapOf(
        "spanish" to "Española", "regional" to "Regional", "tapas" to "Tapas", "mediterranean" to "Mediterránea",
        "seafood" to "Marisco", "fish" to "Pescado", "pizza" to "Pizza", "italian" to "Italiana", "pasta" to "Pasta",
        "burger" to "Hamburguesas", "kebab" to "Kebab", "chinese" to "China", "japanese" to "Japonesa",
        "sushi" to "Sushi", "indian" to "India", "mexican" to "Mexicana", "thai" to "Tailandesa", "french" to "Francesa",
        "american" to "Americana", "steak_house" to "Parrilla", "chicken" to "Pollo", "sandwich" to "Bocadillos",
        "coffee_shop" to "Cafetería", "ice_cream" to "Helados", "bakery" to "Panadería", "breakfast" to "Desayunos",
        "tea" to "Té", "vegetarian" to "Vegetariana", "vegan" to "Vegana", "arab" to "Árabe", "lebanese" to "Libanesa",
        "moroccan" to "Marroquí", "greek" to "Griega", "turkish" to "Turca", "international" to "Internacional",
        "local" to "Local", "grill" to "Brasa", "bar" to "Bar", "paella" to "Paellas", "rice" to "Arroces",
    )

    fun cuisine(raw: String?): String? {
        val items = raw?.split(';')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.take(MAX_CUISINES).orEmpty()
        if (items.isEmpty()) return null
        return items.joinToString(" · ") { CUISINES[it] ?: it.replace('_', ' ').replaceFirstChar { c -> c.uppercase() } }
    }

    /** `es:Palacio Real de Madrid` -> `https://es.wikipedia.org/wiki/Palacio_Real_de_Madrid`; sin prefijo de idioma, no es fiable. */
    fun wikipediaUrl(raw: String?): String? {
        val value = raw?.trim() ?: return null
        val lang = value.substringBefore(':', "")
        val title = value.substringAfter(':', "")
        if (lang.length !in 2..3 || !lang.all { it.isLetter() } || title.isEmpty()) return null
        val encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%2F", "/").replace("+", "_")
        return "https://$lang.wikipedia.org/wiki/$encoded"
    }

    /** `start_date=1565` / `C16` / `~1300` -> «SIGLO XVI», «SIGLO XIV». */
    fun century(startDate: String?): String? {
        val value = startDate?.trim() ?: return null
        val century = if (Regex("""^C(\d{1,2})$""").matches(value)) {
            value.drop(1).toInt()
        } else {
            Regex("""\d{3,4}""").find(value)?.value?.toInt()?.let { (it - 1) / 100 + 1 }
        } ?: return null
        if (century !in 1..21) return null
        return "SIGLO ${roman(century)}"
    }

    private fun roman(n: Int): String {
        val numerals = listOf(10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")
        var rest = n
        val sb = StringBuilder()
        for ((value, symbol) in numerals) while (rest >= value) { sb.append(symbol); rest -= value }
        return sb.toString()
    }

    private const val MAX_DESCRIPTION = 400
    private const val MAX_CUISINES = 3
    private const val MIN_PHONE_DIGITS = 6
}
