package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

data class QuickAccessPlace(val place: Place, val label: String, val isHome: Boolean,
                            val isFavorite: Boolean, val preferredMode: TravelMode?)

// ---- F8a: favoritos, listas y marcadores especiales (D-42, D-44) ----------------------------------------------

enum class SpecialPlace { CASA, TRABAJO }
enum class SavedListKind { FAVORITOS, QUIERO_IR, PROPIA }       // FAVORITOS y QUIERO_IR se crean solas y no se borran

/** Ids fijos que Room siembra en `onCreate` (D-42): estables para quien necesite Favoritos/Quiero ir sin
 *  consultar antes [SavedPlacesRepository.lists] (accesos rápidos G.14, coche G.15). */
object SavedListIds {
    const val FAVORITOS = 1L
    const val QUIERO_IR = 2L
}

data class SavedList(val id: Long, val name: String, val kind: SavedListKind, val count: Int, val position: Int)

data class SavedPlace(
    val place: Place,                    // copia del Place al guardar: funciona sin red (§10.6)
    val listIds: Set<Long>,
    val special: SpecialPlace?,          // como mucho un CASA y un TRABAJO en toda la base
    val preferredMode: TravelMode?,      // null → DefaultModeUseCase (pie < 2 km, si no coche)
    val savedAtMs: Long,
)

interface SavedPlacesRepository {
    val isAvailable: Boolean                              // Room: true
    fun quickAccess(): Flow<List<QuickAccessPlace>>       // Casa, Trabajo y Favoritos por fecha (máx. 8)
    fun home(): Flow<QuickAccessPlace?>
    fun savedIds(): Flow<Set<String>>                     // en alguna lista o Casa/Trabajo
    fun searchLocal(query: String): Flow<List<SearchResult>>  // source = GUARDADO; sin tildes ni mayúsculas; «cafe» → «Café Plaza»
    suspend fun toggleSaved(place: Place): Boolean        // alterna en FAVORITOS; true si queda guardado
    // F8a
    fun lists(): Flow<List<SavedList>>                    // por position; FAVORITOS primero, QUIERO_IR después
    fun places(listId: Long): Flow<List<SavedPlace>>      // más reciente primero
    fun allSaved(): Flow<List<SavedPlace>>                // capa `saved` del mapa
    fun special(): Flow<Map<SpecialPlace, SavedPlace>>
    suspend fun get(placeId: String): SavedPlace?
    suspend fun match(place: Place): SavedPlace?          // mismo id, o < 15 m y mismo nombre normalizado (POI del mapa «geo:» vs Photon «osm:»)
    suspend fun setMembership(place: Place, listIds: Set<Long>)   // conjunto vacío y sin special → se borra el lugar
    suspend fun setSpecial(kind: SpecialPlace, place: Place?)     // null = quitar; al poner, también entra en FAVORITOS (maqueta: Casa con «FAV»)
    suspend fun setPreferredMode(placeId: String, mode: TravelMode?)
    suspend fun createList(name: String): Long
    suspend fun renameList(id: Long, name: String)
    /** Nombre propio de un lugar guardado (Casa/Trabajo incluidos); volver a guardarlo lo conserva. Solo Room lo
     *  implementa: las fakes de los tests no lo necesitan. */
    suspend fun renamePlace(placeId: String, name: String) {}
    suspend fun deleteList(id: Long)                      // IllegalArgumentException si es FAVORITOS/QUIERO_IR
    suspend fun remove(placeId: String)                   // de todas las listas; Casa/Trabajo se conservan
}

sealed interface RecentItem {
    val id: String
    data class Lugar(override val id: String, val place: Place, val whenMs: Long) : RecentItem
    data class Ruta(override val id: String, val title: String, val mode: TravelMode, val whenMs: Long) : RecentItem
}
interface RecentsRepository {
    fun recents(): Flow<List<RecentItem>>
    suspend fun addPlace(place: Place)
    suspend fun remove(id: String)
}
