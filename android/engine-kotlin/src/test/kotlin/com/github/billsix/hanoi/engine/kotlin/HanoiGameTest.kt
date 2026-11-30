package com.github.billsix.hanoi.engine.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The model: ported from `python/tests/test_hanoimodel.py` and the `hanoimodel.py` doctests. */
class HanoiGameTest {
    @Test
    fun freshGameStacksEveryDiscOnTheFirstTower() {
        val game: HanoiGame = HanoiGame(3)
        assertEquals(listOf(listOf(3, 2, 1), emptyList(), emptyList()), game.towers)
        assertEquals(3, game.discCount)
        assertEquals(0, game.currentMoves)
        assertFalse(game.isWon())
        assertEquals(listOf(TowerMove(0, 1), TowerMove(0, 2)), game.moveOptions())
    }

    @Test
    fun successiveMovesUpdateTheTowersAndTheMoveOptions() {
        val game: HanoiGame = HanoiGame(3)

        fun makeMove(ordinal: Int) {
            assertTrue(game.makeMove(game.moveOptions()[ordinal]))
        }

        makeMove(0)
        assertEquals(listOf(listOf(3, 2), listOf(1), emptyList()), game.towers)
        assertEquals(
            listOf(TowerMove(0, 2), TowerMove(1, 0), TowerMove(1, 2)),
            game.moveOptions(),
        )

        makeMove(2)
        assertEquals(listOf(listOf(3, 2), emptyList(), listOf(1)), game.towers)
        assertEquals(
            listOf(TowerMove(0, 1), TowerMove(2, 0), TowerMove(2, 1)),
            game.moveOptions(),
        )

        makeMove(0)
        assertEquals(listOf(listOf(3), listOf(2), listOf(1)), game.towers)
        assertEquals(
            listOf(TowerMove(1, 0), TowerMove(2, 0), TowerMove(2, 1)),
            game.moveOptions(),
        )

        makeMove(2)
        assertEquals(listOf(listOf(3), listOf(2, 1), emptyList()), game.towers)
        assertEquals(
            listOf(TowerMove(0, 2), TowerMove(1, 0), TowerMove(1, 2)),
            game.moveOptions(),
        )
        assertEquals(4, game.currentMoves)
    }

    @Test
    fun illegalMovesAreRefusedAndNotCounted() {
        val game: HanoiGame = HanoiGame(2)
        assertFalse(game.makeMove(TowerMove(1, 0))) // empty source
        assertFalse(game.makeMove(TowerMove(0, 0))) // same tower
        assertTrue(game.makeMove(TowerMove(0, 2)))
        assertFalse(game.makeMove(TowerMove(0, 2))) // larger on smaller
        assertEquals(1, game.currentMoves)
        assertEquals(listOf(listOf(2), emptyList(), listOf(1)), game.towers)
    }

    @Test
    fun allDiscsOnTheThirdTowerIsAWin() {
        val game: HanoiGame = HanoiGame(1)
        assertTrue(game.makeMove(TowerMove(0, 2)))
        assertTrue(game.isWon())
    }
}
