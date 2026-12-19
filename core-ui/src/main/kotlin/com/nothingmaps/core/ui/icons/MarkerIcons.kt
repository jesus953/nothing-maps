package com.nothingmaps.core.ui.icons

import com.nothingmaps.core.model.MarkerIcon
import com.nothingmaps.core.ui.R

/**
 * Los 20 iconos de marcador propio (D-45, §8, G.2): los SVG de `iconos/marcadores`, convertidos
 * una vez a VectorDrawable por `tools/icons_to_vd.py` (mismo pipeline que [NIcons]). No editar a
 * mano: regenerar el script si cambian los SVG de origen.
 *
 * Rejilla del editor (D-45, orden 5×4 = orden de [MarkerIcon.entries]).
 */
object MarkerIcons {

    /** Drawable (`ic_mk_<key>`) del icono, para `painterResource`. */
    fun drawable(icon: MarkerIcon): Int = when (icon) {
        MarkerIcon.PUNTO -> R.drawable.ic_mk_punto
        MarkerIcon.CORAZON -> R.drawable.ic_mk_corazon
        MarkerIcon.BANDERIN -> R.drawable.ic_mk_banderin
        MarkerIcon.MI_COCHE -> R.drawable.ic_mk_mi_coche
        MarkerIcon.TIENDA -> R.drawable.ic_mk_tienda
        MarkerIcon.CUMBRE -> R.drawable.ic_mk_cumbre
        MarkerIcon.FUENTE -> R.drawable.ic_mk_fuente
        MarkerIcon.ARBOL -> R.drawable.ic_mk_arbol
        MarkerIcon.PESCA -> R.drawable.ic_mk_pesca
        MarkerIcon.BARCO -> R.drawable.ic_mk_barco
        MarkerIcon.FOTO -> R.drawable.ic_mk_foto
        MarkerIcon.CAMA -> R.drawable.ic_mk_cama
        MarkerIcon.COPA -> R.drawable.ic_mk_copa
        MarkerIcon.COMPRAS -> R.drawable.ic_mk_compras
        MarkerIcon.HUELLA -> R.drawable.ic_mk_huella
        MarkerIcon.GRUPO -> R.drawable.ic_mk_grupo
        MarkerIcon.MALETIN -> R.drawable.ic_mk_maletin
        MarkerIcon.LLAVE -> R.drawable.ic_mk_llave
        MarkerIcon.ENCHUFE -> R.drawable.ic_mk_enchufe
        MarkerIcon.PELIGRO -> R.drawable.ic_mk_peligro
    }

    /** Nombre en español del icono (`strings_marcadores.xml`), para la rejilla y accesibilidad. */
    fun label(icon: MarkerIcon): Int = when (icon) {
        MarkerIcon.PUNTO -> R.string.mk_punto
        MarkerIcon.CORAZON -> R.string.mk_corazon
        MarkerIcon.BANDERIN -> R.string.mk_banderin
        MarkerIcon.MI_COCHE -> R.string.mk_mi_coche
        MarkerIcon.TIENDA -> R.string.mk_tienda
        MarkerIcon.CUMBRE -> R.string.mk_cumbre
        MarkerIcon.FUENTE -> R.string.mk_fuente
        MarkerIcon.ARBOL -> R.string.mk_arbol
        MarkerIcon.PESCA -> R.string.mk_pesca
        MarkerIcon.BARCO -> R.string.mk_barco
        MarkerIcon.FOTO -> R.string.mk_foto
        MarkerIcon.CAMA -> R.string.mk_cama
        MarkerIcon.COPA -> R.string.mk_copa
        MarkerIcon.COMPRAS -> R.string.mk_compras
        MarkerIcon.HUELLA -> R.string.mk_huella
        MarkerIcon.GRUPO -> R.string.mk_grupo
        MarkerIcon.MALETIN -> R.string.mk_maletin
        MarkerIcon.LLAVE -> R.string.mk_llave
        MarkerIcon.ENCHUFE -> R.string.mk_enchufe
        MarkerIcon.PELIGRO -> R.string.mk_peligro
    }
}
