package com.nothingmaps.core.map

import androidx.compose.runtime.compositionLocalOf
import org.maplibre.android.style.expressions.Expression

/**
 * Valor del ajuste «Mostrar negocios en el mapa» para todos los [NothingMap] de la app (lo provee `:app` desde
 * `AppPreferences.showBusinesses`, así Explorar, planificador, navegación y recorridos lo respetan sin que cada
 * pantalla lo cablee). Por defecto activado.
 */
val LocalShowBusinesses = compositionLocalOf { true }

/**
 * Qué POIs de OpenMapTiles (`class`/`subclass`) siguen visibles con el ajuste «Mostrar negocios en el mapa»
 * apagado (decisión del cliente): los emblemáticos —iglesias, castillos, museos, miradores, monumentos, atracciones,
 * playas, parques…— y la infraestructura pública (ayuntamiento, colegios, hospitales, aparcamientos, paradas,
 * correos). Todo lo demás con icono es negocio (tiendas, bares, restaurantes, cafés, bancos, cajeros, hoteles,
 * farmacias, gasolineras, peluquerías, oficinas…) y se oculta.
 *
 * Son las mismas dos listas que `tools/style-preview/build-style.mjs` escribe en el metadata del estilo
 * (`nm:poi-siempre-clases` / `nm:poi-siempre-subclases`); `PoiVisibilityTest` comprueba que coinciden.
 */
object PoiVisibility {
    val ALWAYS_CLASSES: List<String> = listOf(
        "castle", "sally_port", "monument", "museum", "art_gallery", "attraction", "place_of_worship",
        "town_hall", "park", "beach", "zoo", "aquarium", "theme_park", "water_park", "theatre", "parking",
        "bicycle_parking", "motorcycle_parking", "bus", "school", "college", "university", "kindergarten", "hospital",
        "railway", "ferry_terminal", "aerialway",
    )
    val ALWAYS_SUBCLASSES: List<String> = listOf(
        "viewpoint", "ruins", "castle", "fort", "beach_resort", "bus_stop", "bus_station", "post_office",
        "subway_entrance", "train_station_entrance",
    )

    /** Texto JSON de la expresión de filtro «no es un negocio» (`match` por `class`, y si no, por `subclass`). */
    internal fun hideBusinessesJson(): String {
        fun quoted(items: List<String>) = items.joinToString(",", "[", "]") { "\"$it\"" }
        return "[\"match\",[\"get\",\"class\"]," + quoted(ALWAYS_CLASSES) + ",true," +
            "[\"match\",[\"get\",\"subclass\"]," + quoted(ALWAYS_SUBCLASSES) + ",true,false]]"
    }

    /** Filtro de capa que deja pasar solo los POIs que no son negocios. */
    fun hideBusinessesFilter(): Expression = Expression.raw(hideBusinessesJson())
}
