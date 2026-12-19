package com.nothingmaps.core.ui.icons

import com.nothingmaps.core.model.ManeuverKind
import com.nothingmaps.core.model.PoiCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DotPatternsTest {

    private fun rowsOf(chars: List<String>): Array<BooleanArray> =
        chars.map { row -> BooleanArray(row.length) { i -> row[i] == '#' } }.toTypedArray()

    private fun assertMatrix(expected: List<String>, actual: Array<BooleanArray>) {
        val expectedMatrix = rowsOf(expected)
        assertEquals(expectedMatrix.size, actual.size)
        for (r in expectedMatrix.indices) {
            assertTrue(
                expectedMatrix[r].contentEquals(actual[r]),
                "fila $r difiere: esperado ${expected[r]}",
            )
        }
    }

    @Test
    fun `recto coincide con maniobras json`() {
        assertMatrix(
            listOf(
                "....#....",
                "...###...",
                "..#.#.#..",
                ".#..#..#.",
                "....#....",
                "....#....",
                "....#....",
                "....#....",
                "....#....",
            ),
            DotPatterns.RECTO,
        )
    }

    @Test
    fun `derecha coincide con maniobras json`() {
        assertMatrix(
            listOf(
                ".........",
                "......#..",
                ".......#.",
                "..#######",
                "..#....#.",
                "..#...#..",
                "..#......",
                "..#......",
                "..#......",
            ),
            DotPatterns.DERECHA,
        )
    }

    @Test
    fun `izquierda coincide con maniobras json`() {
        assertMatrix(
            listOf(
                ".........",
                "..#......",
                ".#.......",
                "#######..",
                ".#....#..",
                "..#...#..",
                "......#..",
                "......#..",
                "......#..",
            ),
            DotPatterns.IZQUIERDA,
        )
    }

    @Test
    fun `leve_derecha coincide con maniobras json`() {
        assertMatrix(
            listOf(
                "....#####",
                ".......##",
                "......#.#",
                ".....#..#",
                "....#...#",
                "...#.....",
                "...#.....",
                "...#.....",
                "...#.....",
            ),
            DotPatterns.LEVE_DERECHA,
        )
    }

    @Test
    fun `leve_izquierda coincide con maniobras json`() {
        assertMatrix(
            listOf(
                "#####....",
                "##.......",
                "#.#......",
                "#..#.....",
                "#...#....",
                ".....#...",
                ".....#...",
                ".....#...",
                ".....#...",
            ),
            DotPatterns.LEVE_IZQUIERDA,
        )
    }

    @Test
    fun `cambio_sentido coincide con maniobras json`() {
        assertMatrix(
            listOf(
                "...##....",
                "..#..#...",
                ".#....#..",
                ".#....#..",
                ".#....#..",
                "###...#..",
                ".#....#..",
                "......#..",
                "......#..",
            ),
            DotPatterns.CAMBIO_SENTIDO,
        )
    }

    @Test
    fun `rotonda coincide con maniobras json`() {
        assertMatrix(
            listOf(
                "......###",
                "...###.##",
                "..#...#.#",
                ".#.....#.",
                ".#.....#.",
                ".#.....#.",
                "..#...#..",
                "...###...",
                "....#....",
            ),
            DotPatterns.ROTONDA,
        )
    }

    @Test
    fun `llegada coincide con maniobras json`() {
        assertMatrix(
            listOf(
                ".#####...",
                ".######..",
                ".#####...",
                ".#.......",
                ".#.......",
                ".#.......",
                ".#.......",
                ".#.......",
                "###......",
            ),
            DotPatterns.LLEGADA,
        )
    }

    @Test
    fun `todo ManeuverKind tiene icono`() {
        ManeuverKind.entries.forEach { kind ->
            assertTrue(NIcons.maneuver(kind) != 0, "sin icono para $kind")
        }
    }

    @Test
    fun `toda PoiCategory salvo OTRO tiene icono propio`() {
        PoiCategory.entries.forEach { category ->
            val icon = NIcons.poi(category)
            assertTrue(icon != 0, "sin icono para $category")
            if (category == PoiCategory.OTRO) {
                assertEquals(NIcons.marcador, icon)
            } else {
                assertTrue(icon != NIcons.marcador, "$category no debería usar el marcador genérico")
            }
        }
    }
}
