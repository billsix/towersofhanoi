package com.github.billsix.hanoi.engine

/**
 * A saved, named sequence of moves.
 *
 * @property name the name it was saved under.
 * @property discCount the disc count of the game it was saved from.
 * @property moves the moves in physical peg numbers, whatever labelling was active when they
 *   were made. When the recipe is applied, the same numbers are read as labels under the
 *   labelling current at that time.
 * @property startPeg the physical peg (1 to 3) the solved game started on.
 * @property goalPeg the physical peg (1 to 3) the solved game ended on. Both are shown with
 *   the recipe; applying it never uses them.
 */
data class Recipe(
    val name: String,
    val discCount: Int,
    val moves: List<Move>,
    val startPeg: Int = 1,
    val goalPeg: Int = 3,
)

/**
 * The outcome of [HanoiEngine.saveRecipe].
 *
 * @property recipe the recipe as saved.
 * @property overwrote whether a recipe of that name existed and was replaced.
 * @property message the confirmation line, `Saved recipe '<name>'.` or
 *   `Overwrote recipe '<name>'.`
 */
data class SaveResult(val recipe: Recipe, val overwrote: Boolean, val message: String)

/**
 * One row of the rebinding key: a label and the physical peg wearing it.
 *
 * @property label the label, 1 to 3.
 * @property peg the physical peg number the label sits on.
 */
data class Binding(val label: Int, val peg: Int)

/**
 * The three-panel rebinding view: moves written in labels, the label-to-peg key, and the same
 * moves on the physical pegs. [labelMoves] and [reboundMoves] have the same length and line up
 * move for move.
 *
 * @property leftHeader the heading of the label-move panel: `Recipe (its labels)` for an
 *   applied recipe, `Move (your labels)` for a single move.
 * @property labelMoves the moves in labels.
 * @property bindings the key, one row per label 1, 2, 3.
 * @property reboundMoves the moves in physical peg numbers.
 * @property textLines the three panels as aligned text columns, for a fixed-width font.
 */
data class RebindingView(
    val leftHeader: String,
    val labelMoves: List<Move>,
    val bindings: List<Binding>,
    val reboundMoves: List<Move>,
    val textLines: List<String>,
)

/** The outcome of [HanoiEngine.applyRecipe]. */
sealed interface ApplyResult {
    /** The text log of the application, as a text interface prints it. */
    val lines: List<String>

    /**
     * No recipe has that name; the game is unchanged.
     *
     * @property name the name that was asked for.
     */
    data class NotFound(val name: String, override val lines: List<String>) : ApplyResult

    /**
     * The recipe was replayed, wholly or up to its first illegal move.
     *
     * @property recipe the recipe that was applied.
     * @property rebinding the three-panel view of the whole recipe under the current
     *   labelling; `null` under the default labelling.
     * @property appliedMoves the moves that were made, in physical peg numbers.
     * @property stoppedMessage why the replay stopped early, or `null` when every move of the
     *   recipe was made.
     * @property winState the win state after the replay.
     */
    data class Applied(
        val recipe: Recipe,
        val rebinding: RebindingView?,
        val appliedMoves: List<Move>,
        val stoppedMessage: String?,
        override val lines: List<String>,
        val winState: WinState,
    ) : ApplyResult
}
