package com.github.billsix.hanoi.engine

/**
 * One of the six ways the labels 1, 2, 3 can sit on the three physical pegs.
 *
 * @property labels the labels worn by physical pegs 1, 2, 3, in that order.
 */
enum class Labelling(val labels: List<Int>) {
    /** The default: each peg wears its own number. */
    ONE_TWO_THREE(listOf(1, 2, 3)),

    /** Pegs 1, 2, 3 show as 1, 3, 2. */
    ONE_THREE_TWO(listOf(1, 3, 2)),

    /** Pegs 1, 2, 3 show as 2, 1, 3. */
    TWO_ONE_THREE(listOf(2, 1, 3)),

    /** Pegs 1, 2, 3 show as 2, 3, 1. */
    TWO_THREE_ONE(listOf(2, 3, 1)),

    /** Pegs 1, 2, 3 show as 3, 1, 2. */
    THREE_ONE_TWO(listOf(3, 1, 2)),

    /** Pegs 1, 2, 3 show as 3, 2, 1. */
    THREE_TWO_ONE(listOf(3, 2, 1)),
}

/**
 * A move of one disc between two pegs, numbered from 1.
 *
 * Whether [from] and [to] are labels or physical peg numbers is stated by the property that
 * holds the move.
 *
 * @property from the peg the top disc is taken from.
 * @property to the peg the disc is placed on.
 */
data class Move(val from: Int, val to: Int)

/**
 * One physical peg of a board.
 *
 * @property number the peg's physical number, 1 to 3.
 * @property label the label the peg wears under the board's labelling. A user interface that
 *   colours pegs chooses the colour by this label, not by [number].
 * @property discs the sizes of the discs on the peg, bottom first; a larger number is a larger
 *   disc.
 */
data class PegState(val number: Int, val label: Int, val discs: List<Int>)

/**
 * A board: where every disc is, and how the pegs are labelled.
 *
 * @property discCount the number of discs in the game.
 * @property labelling the labelling the pegs wear.
 * @property pegs the three pegs in physical order.
 * @property moveCount how many moves led to this board.
 * @property textLines the board drawn as equal-width text lines, top first: the pegs with
 *   their discs, a base line, the label row, and, when [labelling] is not the default, a row
 *   with the physical numbers 1 2 3 beneath it. Meant for a fixed-width font.
 */
data class BoardState(
    val discCount: Int,
    val labelling: Labelling,
    val pegs: List<PegState>,
    val moveCount: Int,
    val textLines: List<String>,
)

/**
 * One line of the move history.
 *
 * @property number the move's position in the game, from 1.
 * @property move the move in physical peg numbers.
 * @property text the display line, `<number>. <from> -> <to>`.
 */
data class HistoryEntry(val number: Int, val move: Move, val text: String)
