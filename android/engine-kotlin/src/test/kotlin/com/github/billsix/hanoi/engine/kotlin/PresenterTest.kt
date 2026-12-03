package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The presenter: ported from `python/tests/test_presenter.py` and the `presenter.py` doctests. */
class PresenterTest {
    @Test
    fun labellingForRoundTrip() {
        val expected: Map<List<Int>, Labelling> =
            mapOf(
                listOf(1, 2, 3) to Labelling.ONE_TWO_THREE,
                listOf(1, 3, 2) to Labelling.ONE_THREE_TWO,
                listOf(2, 1, 3) to Labelling.TWO_ONE_THREE,
                listOf(2, 3, 1) to Labelling.TWO_THREE_ONE,
                listOf(3, 1, 2) to Labelling.THREE_ONE_TWO,
                listOf(3, 2, 1) to Labelling.THREE_TWO_ONE,
            )
        for ((labels: List<Int>, labelling: Labelling) in expected) {
            assertEquals(labelling, labellingFor(labels))
            assertEquals(labels, labelling.labels)
        }
        assertEquals(6, Labelling.entries.size)
        assertNull(labellingFor(listOf(1, 1, 1)))
        assertNull(labellingFor(listOf(4, 1, 2)))
    }

    @Test
    fun labelHelpers() {
        assertEquals(2, Labelling.ONE_TWO_THREE.labelOnTower(1))
        assertEquals(3, Labelling.ONE_THREE_TWO.labelOnTower(1))
        assertEquals(2, Labelling.ONE_THREE_TWO.labelOnTower(2))
        assertEquals(1, Labelling.ONE_THREE_TWO.towerWearing(3))
        assertNull(Labelling.ONE_THREE_TWO.towerWearing(4))
        assertNull(Labelling.ONE_THREE_TWO.towerWearing(0))
        assertEquals(TowerMove(0, 1), Labelling.ONE_THREE_TWO.labelsToTowers(1, 3))
        assertNull(Labelling.ONE_THREE_TWO.labelsToTowers(1, 9))
    }

    @Test
    fun layoutMaths() {
        assertEquals(5, pegVisualWidth(3))
        assertEquals(9, pegVisualWidth(5))
        assertEquals(25, totalWidth(3))
        assertEquals(37, totalWidth(5))
        assertEquals(listOf(1, 3, 5), listOf(1, 2, 3).map(::diskCharWidth))
        assertEquals(listOf(2, 1, 0), listOf(1, 2, 3).map { size: Int -> paddingLeft(3, size) })
        assertEquals(listOf(2, 12, 22), listOf(0, 1, 2).map { tower: Int -> pegCenterX(3, tower) })
        assertEquals(listOf(4, 18, 32), listOf(0, 1, 2).map { tower: Int -> pegCenterX(5, tower) })
        assertEquals(29, minCols(3))
    }

    @Test
    fun renderFreshBoard() {
        assertEquals(
            listOf(
                "  |         |         |  ",
                "  *         |         |  ",
                " ***        |         |  ",
                "*****       |         |  ",
                "=========================",
                "  1         2         3  ",
            ),
            render(HanoiGame(3), Labelling.ONE_TWO_THREE),
        )
        assertEquals(emptyList(), render(HanoiGame(0), Labelling.ONE_TWO_THREE))
    }

    @Test
    fun renderAfterOneMove() {
        val game: HanoiGame = HanoiGame(3)
        assertTrue(game.makeMove(TowerMove(0, 2)))
        assertEquals(
            listOf(
                "  |         |         |  ",
                "  |         |         |  ",
                " ***        |         |  ",
                "*****       |         *  ",
                "=========================",
                "  1         2         3  ",
            ),
            render(game, Labelling.ONE_TWO_THREE),
        )
    }

    @Test
    fun renderLabelDigitsChangeWithLabelling() {
        val lines: List<String> = render(HanoiGame(3), Labelling.THREE_TWO_ONE)
        assertEquals("  3         2         1  ", lines[lines.size - 2])
        assertEquals("  1         2         3  ", lines.last())
    }

    @Test
    fun renderOmitsDefaultReferenceRowUnderDefaultLabelling() {
        val lines: List<String> = render(HanoiGame(3), Labelling.ONE_TWO_THREE)
        assertEquals(3 + 3, lines.size)
        assertEquals("  1         2         3  ", lines.last())
    }

    @Test
    fun renderAppendsDefaultReferenceRowWhenRelabelled() {
        val lines: List<String> = render(HanoiGame(3), Labelling.ONE_THREE_TWO)
        assertEquals(3 + 4, lines.size)
        assertEquals("  1         3         2  ", lines[lines.size - 2])
        assertEquals("  1         2         3  ", lines.last())
    }

    @Test
    fun renderDimensions() {
        for (discCount: Int in listOf(1, 2, 3, 5, 8)) {
            val lines: List<String> = render(HanoiGame(discCount), Labelling.ONE_TWO_THREE)
            assertEquals(discCount + 3, lines.size)
            for (line: String in lines) {
                assertEquals(totalWidth(discCount), line.length)
            }
        }
    }

    @Test
    fun renderWithLegendAppendsMoveCount() {
        val game: HanoiGame = HanoiGame(2)
        assertEquals("Moves: 0", renderWithLegend(game, Labelling.ONE_TWO_THREE).last())
        assertTrue(game.makeMove(game.moveOptions()[0]))
        assertEquals("Moves: 1", renderWithLegend(game, Labelling.ONE_TWO_THREE).last())
    }

    @Test
    fun moveTally() {
        assertEquals(
            listOf("1. 1 -> 3", "2. 1 -> 2", "3. 3 -> 2"),
            formatMoveTally(listOf(Move(1, 3), Move(1, 2), Move(3, 2))),
        )
        assertEquals(emptyList(), formatMoveTally(emptyList()))
    }

    @Test
    fun winCelebration() {
        assertEquals("solve-3-1to3", defaultRecipeName(3, 1, 3))
        assertEquals("solve-1-2to1", defaultRecipeName(1, 2, 1))
        assertEquals(7, minMoves(3))
        assertEquals(
            listOf(
                "Congratulations — you solved it in 7 moves!",
                "Optimal — the fewest possible for 3 discs.",
                "You can save this solution as a recipe and replay it on a new game —",
                "even a bigger stack — by relabelling the pegs.",
                "That is the method: \"solve small, relabel, replay\".",
            ),
            formatWinCelebration(3, 7, 7, firstWin = true),
        )
        assertEquals(
            listOf(
                "Congratulations — you solved it in 9 moves!",
                "That is 2 more than the optimal 7 for 3 discs.",
            ),
            formatWinCelebration(3, 9, 7, firstWin = false),
        )
        assertEquals(
            "Congratulations — you solved it in 1 move!",
            formatWinCelebration(1, 1, 1, firstWin = false).first(),
        )
    }

    @Test
    fun howToPlayStatesTheRule() {
        assertTrue("Never place a larger disc on a smaller one." in HOWTO_TEXT)
        assertEquals(11, HOWTO_TEXT.lines().size)
    }
}
