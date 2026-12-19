package com.nothingmaps.glyph

import android.content.Context

/** Flavor "generic": sin SDK, sin luces. La app funciona igual; el botón Glyph no se muestra. */
object GlyphControllerFactory {
    fun create(context: Context): GlyphController = NoopGlyphController
}
