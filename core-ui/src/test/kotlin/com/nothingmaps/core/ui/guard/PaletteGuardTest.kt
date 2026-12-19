package com.nothingmaps.core.ui.guard

import java.io.File
import kotlin.test.Test
import kotlin.test.fail

/**
 * Guarda de paleta (brief parrafo tres punto tres, plan T0.1): prohibe construir Color a partir de un
 * literal hexadecimal en cualquier fichero Kotlin del repositorio salvo NothingColors.kt.
 *
 * Unica excepcion: MinimapHudColors.kt, los colores propios del HUD de la skin "Neon Coast" (pinta su propio
 * mundo, fuera de la paleta Nothing). Cualquier color nuevo de esa skin va en ese fichero, no suelto.
 *
 * No escanea glyph-code: es el modulo Glyph ya escrito (D-05), aislado a proposito y sin depender de
 * core-ui/NothingColors; su codigo no se toca en F0.
 *
 * Comprobacion manual de la guarda (no forma parte del test automatico): crea un .kt trampa en otro
 * modulo con una construccion de color a partir de un literal hexadecimal, ejecuta este test y
 * verifica que falla; luego borralo.
 */
class PaletteGuardTest {

    @Test
    fun `ningun color hexadecimal fuera de NothingColors kt`() {
        val root = findRepoRoot()
        val offenders = root.walkTopDown()
            .onEnter { dir -> dir.name !in IGNORED_DIRS }
            .filter { it.isFile && it.extension == "kt" && it.name !in IGNORED_FILES }
            .filter { COLOR_LITERAL.containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).path }
            .toList()

        if (offenders.isNotEmpty()) {
            fail(
                "Construccion de Color con literal hexadecimal prohibida fuera de NothingColors.kt " +
                    "(brief 3.3). Ficheros:\n" + offenders.joinToString("\n") { "  - $it" },
            )
        }
    }

    private fun findRepoRoot(): File {
        val startDir = System.getProperty("user.dir") ?: error("No se pudo leer user.dir")
        var dir = File(startDir).absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("No se encontro settings.gradle.kts subiendo desde $startDir")
        }
        return dir
    }

    private companion object {
        // Color(0xAARRGGBB) o Color(color = 0x...): "Color(" seguido, tras espacios opcionales y un
        // posible "color =", de un literal hexadecimal 0x/0X.
        val COLOR_LITERAL = Regex("""Color\(\s*(color\s*=\s*)?0[xX][0-9a-fA-F]+""")
        val IGNORED_DIRS = setOf("build", ".gradle", ".git", ".idea", ".kotlin", "glyph-code")
        val IGNORED_FILES = setOf("NothingColors.kt", "MinimapHudColors.kt", "PaletteGuardTest.kt")
    }
}
