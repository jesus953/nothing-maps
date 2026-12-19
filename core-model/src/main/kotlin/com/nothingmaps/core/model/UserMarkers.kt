package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

/** Orden = orden de la rejilla 5×4 (D-45, propuesta aprobada por el cliente 2026-09-26). `key` = `iconos/marcadores/<key>.svg`
 *  = drawable `ic_mk_<key>` = sprite `mk-<key>(-inv)`. En Room se guarda la [key] (no el ordinal): reordenar el enum o
 *  cambiar iconos no rompe datos guardados; una key desconocida cae a [PUNTO]. */
enum class MarkerIcon(val key: String) {
    PUNTO("punto"), CORAZON("corazon"), BANDERIN("banderin"), MI_COCHE("mi_coche"), TIENDA("tienda"),
    CUMBRE("cumbre"), FUENTE("fuente"), ARBOL("arbol"), PESCA("pesca"), BARCO("barco"),
    FOTO("foto"), CAMA("cama"), COPA("copa"), COMPRAS("compras"), HUELLA("huella"),
    GRUPO("grupo"), MALETIN("maletin"), LLAVE("llave"), ENCHUFE("enchufe"), PELIGRO("peligro");

    companion object {
        fun fromKey(key: String?): MarkerIcon = entries.firstOrNull { it.key == key } ?: PUNTO
    }
}

/** Marcador propio «como Google Maps» (D-45): entidad aparte de los guardados (§2.1), siempre visible en el mapa. */
data class UserMarker(
    val id: String,                 // UUID
    val position: LatLng,           // el punto exacto de la pulsación larga (sin ajustar a calle)
    val icon: MarkerIcon,
    val name: String?,              // opcional; recortado, máx. 40 caracteres, "" → null
    val address: String?,           // Photon reverse al crearlo; null sin red (la UI enseña coordenadas)
    val createdAtMs: Long,
    val updatedAtMs: Long,
) {
    val placeId: String get() = "mk:$id"
}

/** [fallbackName] = «Punto marcado» (strings de la UI). */
fun UserMarker.toPlace(fallbackName: String): Place = Place(
    id = placeId,
    name = name ?: address ?: fallbackName,
    position = position,
    kind = PlaceKind.PUNTO_MARCADO,
    address = address,
)

interface UserMarkersRepository {
    val isAvailable: Boolean
    fun markers(): Flow<List<UserMarker>>
    fun search(query: String): Flow<List<UserMarker>>        // por nombre y dirección, sin tildes
    suspend fun get(id: String): UserMarker?
    suspend fun add(position: LatLng, icon: MarkerIcon, name: String?, address: String?): UserMarker
    suspend fun update(id: String, icon: MarkerIcon, name: String?)
    suspend fun delete(id: String): UserMarker?              // devuelve el borrado para «Deshacer»
    suspend fun restore(marker: UserMarker)                  // mismo id y fechas
}
