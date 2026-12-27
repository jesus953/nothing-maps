package com.nothingmaps.core.map

import android.content.Context
import com.nothingmaps.map.data.TileSlicingInterceptor
import com.nothingmaps.core.i18n.Lang
import org.maplibre.android.maps.Style

/**
 * El estilo del mapa con los nombres de ciudades y países en el idioma de la interfaz. `nothing-dark.json` pide
 * `name:es` (y, si falta, el nombre local): en español se carga tal cual desde el asset; en inglés y portugués se
 * carga el mismo JSON cambiando ese campo por `name:en` / `name:pt`, que vienen en las mismas teselas.
 */
internal fun nothingStyleBuilder(context: Context): Style.Builder {
    val json = runCatching {
        context.assets.open(STYLE_ASSET).bufferedReader().use { it.readText() }
    }.getOrNull() ?: return Style.Builder().fromUri(STYLE_URI)
    val field = mapNameField(Lang.current)
    return Style.Builder().fromJson(slicedStyleJson(if (field != null) localizedStyleJson(json, field) else json))
}

/**
 * El mismo estilo con la fuente de teselas marcada para el troceado ([TileSlicingInterceptor]): el mapa pide
 * teselas hasta z17 y la app las fabrica cortando las z14 del servidor. Sin esto, a partir de z15 MapLibre
 * estira la tesela z14 entera y con mucho zoom en una ciudad va a tirones (cliente, 27-dic).
 */
internal fun slicedStyleJson(json: String): String =
    json.replace("\"$TILEJSON_URL\"", "\"${TileSlicingInterceptor.slicedTileJsonUrl(TILEJSON_URL)}\"")

internal const val TILEJSON_URL = "https://tiles.openfreemap.org/planet"

/** Campo de nombre de las teselas para [lang]; `null` = el del propio estilo (español). */
internal fun mapNameField(lang: Lang): String? = when (lang) {
    Lang.ES -> null
    Lang.EN -> "name:en"
    Lang.PT, Lang.PT_PT -> "name:pt"
}

internal fun localizedStyleJson(json: String, field: String): String = json.replace("\"name:es\"", "\"$field\"")

private const val STYLE_ASSET = "style/nothing-dark.json"
