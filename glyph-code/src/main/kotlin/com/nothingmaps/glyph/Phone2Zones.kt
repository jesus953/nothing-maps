package com.nothingmaps.glyph

/**
 * Índices REALES del array del Glyph SDK para el Nothing Phone (2) (Glyph.DEVICE_22111).
 * Fuente: README del Glyph Developer Kit. Posiciones descritas mirando la TRASERA del teléfono
 * (geometría en glyph/phone2_glyphs.svg del brief).
 */
object Phone2 {
    const val A1 = 0          // arriba-izquierda, tramo largo del "gancho" (alrededor de la cámara)
    const val A2 = 1          // arriba-izquierda, tramo corto
    const val B1 = 2          // diagonal arriba-derecha (junto al flash)
    val C1: IntRange = 3..18  // arco superior del anillo, 16 segmentos: C1_1 abajo-derecha … C1_16 arriba-izquierda
    const val C2 = 19         // arco corto izquierda-arriba
    const val C3 = 20         // vertical izquierda
    const val C4 = 21         // arco inferior largo
    const val C5 = 22         // arco inferior derecha
    const val C6 = 23         // vertical derecha
    const val E1 = 24         // punto inferior
    val D1: IntRange = 25..32 // tira vertical inferior, 8 segmentos: D1_1 abajo … D1_8 arriba

    /** Anillo completo (sin C1) en sentido ANTIHORARIO visto desde atrás: izquierda-arriba → abajo → derecha. */
    val RING_CCW: List<Int> = listOf(C2, C3, C4, C5, C6)
    val RING_CW: List<Int> = RING_CCW.reversed()

    // Grupos de dirección (relativos al sentido de la marcha; ver GlyphMirror si el usuario mira la trasera al revés)
    val LEFT: Set<Int> = setOf(A1, A2, C2, C3)
    val SLIGHT_LEFT: Set<Int> = setOf(C3)
    val RIGHT: Set<Int> = setOf(B1, C5, C6)
    val SLIGHT_RIGHT: Set<Int> = setOf(C6)
    val UTURN: Set<Int> = setOf(C4)
    val ALL_RING: Set<Int> = RING_CCW.toSet()
}
