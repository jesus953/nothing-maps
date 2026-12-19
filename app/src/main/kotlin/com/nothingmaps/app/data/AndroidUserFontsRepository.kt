package com.nothingmaps.app.data

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.nothingmaps.core.model.AppPreferences
import com.nothingmaps.core.model.FontImportError
import com.nothingmaps.core.model.FontImportResult
import com.nothingmaps.core.model.FontRole
import com.nothingmaps.core.model.UserFontsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Implementación Android de [UserFontsRepository] (G.17, cambio del cliente 2026-09-27 §3): copia el fichero
 * elegido por SAF a `filesDir/fonts/<rol>.<ext>`, lo valida con [Typeface.createFromFile] antes de sustituir lo
 * que hubiera (un fichero inválido no toca lo ya guardado) y persiste la ruta en [AppPreferences]
 * ([DataStoreAppPreferences], T8.4). `:app` la registra en [com.nothingmaps.app.di.UserFontsModule].
 */
@Singleton
class AndroidUserFontsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : UserFontsRepository {

    override fun fontPaths(): Flow<Map<FontRole, String?>> = combine(
        prefs.fontPath(FontRole.UI),
        prefs.fontPath(FontRole.MONO),
        prefs.fontPath(FontRole.DOT),
    ) { ui, mono, dot -> mapOf(FontRole.UI to ui, FontRole.MONO to mono, FontRole.DOT to dot) }

    override suspend fun importFont(role: FontRole, sourceUri: String): FontImportResult = withContext(io) {
        val uri = Uri.parse(sourceUri)
        val dest = destFile(role, uri)
        // El temporal conserva la extensión real (.otf/.ttf): algunas versiones de Android deciden el cargador por ella.
        val tmp = File(dest.parentFile, "tmp-${dest.name}")

        val copied = try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext FontImportResult.Error(FontImportError.LECTURA)
            input.use { source ->
                dest.parentFile?.let { dir -> if (!dir.exists() && !dir.mkdirs()) throw IOException("No se pudo crear $dir") }
                tmp.outputStream().use { output -> source.copyTo(output) }
            }
            true
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
        if (!copied) {
            tmp.delete()
            return@withContext FontImportResult.Error(FontImportError.LECTURA)
        }

        // Typeface.createFromFile lanza RuntimeException si el fichero no es una fuente .ttf/.otf válida.
        val valid = try {
            Typeface.Builder(tmp).build() != null || Typeface.createFromFile(tmp) != null
        } catch (e: Throwable) {
            android.util.Log.w("UserFonts", "Fuente rechazada (${tmp.length()} bytes): ${e.javaClass.simpleName}: ${e.message}")
            false
        }
        if (!valid) {
            tmp.delete()
            return@withContext FontImportResult.Error(FontImportError.INVALIDA)
        }

        // Limpia cualquier extensión anterior del mismo rol (p. ej. de .otf a .ttf) antes de instalar la nueva.
        fontsDir().listFiles { file -> file.name.startsWith("${fileBase(role)}.") }?.forEach { it.delete() }
        if (!tmp.renameTo(dest)) {
            tmp.delete()
            return@withContext FontImportResult.Error(FontImportError.LECTURA)
        }
        prefs.setFontPath(role, dest.absolutePath)
        FontImportResult.Ok(dest.absolutePath)
    }

    override suspend fun reset(role: FontRole) = withContext(io) {
        prefs.fontPath(role).first()?.let { path -> File(path).delete() }
        prefs.setFontPath(role, null)
        Unit
    }

    private fun destFile(role: FontRole, uri: Uri): File {
        val ext = displayName(uri)?.substringAfterLast('.', "")?.lowercase()
            ?.takeIf { it == "ttf" || it == "otf" } ?: "ttf"
        return File(fontsDir(), "${fileBase(role)}.$ext")
    }

    private fun fileBase(role: FontRole): String = role.name.lowercase()

    private fun fontsDir(): File = File(context.filesDir, "fonts")

    private fun displayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }
}
