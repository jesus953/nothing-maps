package com.nothingmaps.core.ui.icons

import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.PoiCategory
import com.nothingmaps.core.ui.R

/**
 * Iconos de Nothing Maps (D-20): los 41 SVG de `iconos/ui`, los 17 de `iconos/poi` y el pin,
 * convertidos una vez a VectorDrawable por `tools/icons_to_vd.py`. No editar a mano: regenerar
 * el script si cambian los SVG de origen.
 */
object NIcons {
    val ajustes = R.drawable.ic_ui_ajustes
    val altavoz = R.drawable.ic_ui_altavoz
    val atras = R.drawable.ic_ui_atras
    val aviso = R.drawable.ic_ui_aviso
    val radar = R.drawable.ic_ui_radar
    val bandera = R.drawable.ic_ui_bandera
    val bici = R.drawable.ic_ui_bici
    val brujula = R.drawable.ic_ui_brujula
    val buscar = R.drawable.ic_ui_buscar
    val cambioSentido = R.drawable.ic_ui_cambio_sentido
    val capas = R.drawable.ic_ui_capas
    val casa = R.drawable.ic_ui_casa
    val cerrar = R.drawable.ic_ui_cerrar
    val coche = R.drawable.ic_ui_coche
    val compartir = R.drawable.ic_ui_compartir
    val derecha = R.drawable.ic_ui_derecha
    val escaleras = R.drawable.ic_ui_escaleras
    val estrella = R.drawable.ic_ui_estrella
    val estrellaLlena = R.drawable.ic_ui_estrella_llena
    val glyph = R.drawable.ic_ui_glyph
    val intercambiar = R.drawable.ic_ui_intercambiar
    val izquierda = R.drawable.ic_ui_izquierda
    val leveDerecha = R.drawable.ic_ui_leve_derecha
    val leveIzquierda = R.drawable.ic_ui_leve_izquierda
    val mapa = R.drawable.ic_ui_mapa
    val marcador = R.drawable.ic_ui_marcador
    val mas = R.drawable.ic_ui_mas
    val masZoom = R.drawable.ic_ui_mas_zoom
    val menosZoom = R.drawable.ic_ui_menos_zoom
    val mic = R.drawable.ic_ui_mic
    val monte = R.drawable.ic_ui_monte
    val navegar = R.drawable.ic_ui_navegar
    val pasos = R.drawable.ic_ui_pasos
    val pie = R.drawable.ic_ui_pie
    val recto = R.drawable.ic_ui_recto
    val reloj = R.drawable.ic_ui_reloj
    val rotonda = R.drawable.ic_ui_rotonda
    val ruta = R.drawable.ic_ui_ruta
    val telefono = R.drawable.ic_ui_telefono
    val ubicar = R.drawable.ic_ui_ubicar
    val usuario = R.drawable.ic_ui_usuario
    val web = R.drawable.ic_ui_web

    val pin = R.drawable.ic_pin

    /** Icono POI (§7.6). `OTRO` no tiene SVG propio: usa el marcador genérico; `BAR`…`MONUMENTO` reutilizan otros. */
    fun poi(c: PoiCategory): Int = when (c) {
        PoiCategory.CASTILLO -> R.drawable.ic_poi_castillo
        PoiCategory.PARKING -> R.drawable.ic_poi_parking
        PoiCategory.IGLESIA -> R.drawable.ic_poi_iglesia
        PoiCategory.AYUNTAMIENTO -> R.drawable.ic_poi_ayuntamiento
        PoiCategory.MUSEO -> R.drawable.ic_poi_museo
        PoiCategory.CAFE -> R.drawable.ic_poi_cafe
        PoiCategory.MERCADO -> R.drawable.ic_poi_mercado
        PoiCategory.FARMACIA -> R.drawable.ic_poi_farmacia
        PoiCategory.GASOLINERA -> R.drawable.ic_poi_gasolinera
        PoiCategory.BUS -> R.drawable.ic_poi_bus
        PoiCategory.SALUD -> R.drawable.ic_poi_salud
        PoiCategory.PLAYA -> R.drawable.ic_poi_playa
        PoiCategory.RESTAURANTE -> R.drawable.ic_poi_restaurante
        PoiCategory.SUPER -> R.drawable.ic_poi_super
        PoiCategory.COLEGIO -> R.drawable.ic_poi_colegio
        PoiCategory.MIRADOR -> R.drawable.ic_poi_mirador
        PoiCategory.PARQUE -> R.drawable.ic_poi_parque
        PoiCategory.METRO -> R.drawable.ic_poi_metro
        PoiCategory.TREN -> R.drawable.ic_poi_tren
        PoiCategory.TRANVIA -> R.drawable.ic_poi_tranvia
        PoiCategory.FERRY -> R.drawable.ic_poi_ferry
        PoiCategory.TELEFERICO -> R.drawable.ic_poi_teleferico
        // Sin SVG propio (el cliente no quería iconos nuevos para los negocios): se reutilizan los de marcador/POI más parecidos.
        PoiCategory.BAR -> R.drawable.ic_mk_copa
        PoiCategory.TIENDA -> R.drawable.ic_mk_tienda
        PoiCategory.BANCO -> R.drawable.ic_poi_museo // edificio con columnas, como en el mapa
        PoiCategory.HOTEL -> R.drawable.ic_mk_cama
        PoiCategory.MONUMENTO -> R.drawable.ic_poi_museo
        PoiCategory.OTRO -> marcador
    }

    /** Icono de maniobra (§7.6): los 7 giros de `iconos/ui` + `bandera` para la llegada. */
    fun maneuver(k: ManeuverKind): Int = when (k) {
        ManeuverKind.RECTO -> recto
        ManeuverKind.DERECHA -> derecha
        ManeuverKind.IZQUIERDA -> izquierda
        ManeuverKind.LEVE_DERECHA -> leveDerecha
        ManeuverKind.LEVE_IZQUIERDA -> leveIzquierda
        ManeuverKind.CAMBIO_SENTIDO -> cambioSentido
        ManeuverKind.ROTONDA -> rotonda
        ManeuverKind.LLEGADA -> bandera
    }
}
