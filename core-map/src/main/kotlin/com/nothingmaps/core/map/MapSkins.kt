package com.nothingmaps.core.map

import android.content.Context
import com.nothingmaps.core.map.surface.SurfaceSkinLayer
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Skin del mapa elegida por el usuario, para el mapa del móvil ([NothingMap]). `:core-map` no conoce el motor propio:
 * quien sí lo conoce (la app) deja aquí la skin vigente y cómo crear su capa.
 */
object MapSkins {
    /** "nothing" = el mapa de MapLibre de siempre; cualquier otra = una capa del motor propio encima. */
    val skinId = MutableStateFlow("nothing")

    /** Crea la capa de la skin [id]; null si esa skin no necesita capa. La pone la app al arrancar. */
    @Volatile var factory: ((context: Context, id: String) -> SurfaceSkinLayer?)? = null
}
