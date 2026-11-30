package com.github.billsix.hanoi.engine.kotlin

/**
 * A move between two towers, indexed from 0 (the model's own numbering; labels and the
 * 1-based peg numbers are applied outside the model).
 *
 * @property fromPeg the tower the top disc is taken from.
 * @property toPeg the tower the disc is placed on.
 */
internal data class TowerMove(val fromPeg: Int, val toPeg: Int)

/**
 * The game state: three towers, each a stack of disc sizes, and a move counter.
 *
 * A fresh game stacks discs `discCount` down to 1 on tower 0. Mutation is the point of this
 * class; everything else in the engine reads it through [towers].
 *
 * @property discCount the number of discs the game started with.
 */
internal class HanoiGame(val discCount: Int) {
    private val stacks: List<MutableList<Int>> =
        listOf((discCount downTo 1).toMutableList(), mutableListOf(), mutableListOf())

    /** How many moves have been made. */
    var currentMoves: Int = 0
        private set

    /** A copy of the three towers, each bottom disc first. */
    val towers: List<List<Int>>
        get() = stacks.map { stack: MutableList<Int> -> stack.toList() }

    /** The size of the top disc of tower [peg], or `null` when the tower is empty. */
    fun top(peg: Int): Int? = stacks[peg].lastOrNull()

    /** Whether every disc is on tower 2. */
    fun isWon(): Boolean = stacks[2].size == discCount

    /** Whether the top disc of [move]'s source may go onto its destination. */
    fun isLegal(move: TowerMove): Boolean {
        val moving: Int = top(move.fromPeg) ?: return false
        val under: Int = top(move.toPeg) ?: return true
        return moving <= under
    }

    /** The currently legal moves, in the order (0,1) (0,2) (1,0) (1,2) (2,0) (2,1). */
    fun moveOptions(): List<TowerMove> = ALL_MOVES.filter(::isLegal)

    /**
     * Makes [move] if it is legal, counting it.
     *
     * @return whether the move was made.
     */
    fun makeMove(move: TowerMove): Boolean {
        if (move.fromPeg == move.toPeg || !isLegal(move)) {
            return false
        }
        stacks[move.toPeg].add(stacks[move.fromPeg].removeLast())
        currentMoves += 1
        return true
    }

    private companion object {
        /** Every ordered pair of distinct towers. */
        val ALL_MOVES: List<TowerMove> =
            listOf(
                TowerMove(0, 1),
                TowerMove(0, 2),
                TowerMove(1, 0),
                TowerMove(1, 2),
                TowerMove(2, 0),
                TowerMove(2, 1),
            )
    }
}
