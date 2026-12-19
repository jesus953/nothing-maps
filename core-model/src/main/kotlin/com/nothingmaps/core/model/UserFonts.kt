package com.nothingmaps.core.model

import kotlinx.coroutines.flow.Flow

/** Por qué falló [UserFontsRepository.importFont]. `LECTURA` = no se pudo leer el Uri de SAF (permiso revocado,
 *  fichero borrado entre elegirlo y copiarlo…); `INVALIDA` = se copió pero `Typeface.createFromFile` lo rechazó
 *  (no es una fuente .ttf/.otf válida, o está corrupta). En ambos casos no se toca lo que hubiera guardado. */
enum class FontImportError { LECTURA, INVALIDA }

sealed interface FontImportResult {
    data class Ok(val path: String) : FontImportResult
    data class Error(val reason: FontImportError) : FontImportResult
}

/**
 * Persistencia de las fuentes que el usuario elige en Ajustes §9.9 (cambio del cliente 2026-09-27 §3, G.17): copia
 * el fichero elegido por SAF a `filesDir/fonts/`, lo valida (`Typeface.createFromFile`, un fichero inválido no se
 * guarda) y permite volver a la fuente de fábrica por rol. [LocalNFonts] (D-16, ui-compose) inyecta las rutas de
 * [fontPaths] en caliente.
 *
 * Contrato puro Kotlin (sin `android.net.Uri` para que `:core-model` no dependa de Android): [sourceUri] es el
 * Uri de SAF como `String` (`content://…`); la implementación Android lo parsea con `Uri.parse`.
 */
interface UserFontsRepository {
    /** Rutas actuales por rol (delega en [AppPreferences.fontPath]); `null` = fuente de fábrica. */
    fun fontPaths(): Flow<Map<FontRole, String?>>

    /** Copia [sourceUri] a `filesDir/fonts/` y lo valida antes de guardarlo para [role]. */
    suspend fun importFont(role: FontRole, sourceUri: String): FontImportResult

    /** Vuelve a la fuente de fábrica para [role] (borra el fichero copiado, si lo había). */
    suspend fun reset(role: FontRole)
}
