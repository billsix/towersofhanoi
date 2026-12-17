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

/**
 * One piece of a comparison line (feature-spec §4.12).
 *
 * @property text the text of the piece.
 * @property colourLabel the colour label (1, 2 or 3) it is drawn in, or 0 for the default
 *   colour. A peg of the first recipe and its image in the second share a colour label.
 */
data class ComparisonSegment(val text: String, val colourLabel: Int)

/** The outcome of [HanoiEngine.compareRecipes]. */
sealed interface CompareResult {
    /** The text lines, as a text interface prints them. */
    val lines: List<String>

    /**
     * No recipe has that name.
     *
     * @property name the name that was asked for.
     */
    data class NotFound(val name: String, override val lines: List<String>) : CompareResult

    /** The two recipes have different disc counts and cannot be compared. */
    data class Refused(override val lines: List<String>) : CompareResult

    /**
     * The two recipes side by side under the peg renaming that maps start to start, goal to
     * goal and the third peg to the third peg.
     *
     * @property renaming `renaming[p - 1]` is the peg that peg `p` of the first recipe becomes.
     * @property heading the line naming both recipes, their pegs and the disc count.
     * @property renamingRows the renaming as a table: one row per peg `p` of the first recipe,
     *   two segments each (`peg p`, and the peg it becomes), both in the colour of `p`'s role.
     * @property bindingRows the roles I, T and G as variables: one row per role, two segments
     *   each (`I = <peg>` for each recipe), both in the role's colour.
     * @property rebindingRows the renaming in the first recipe's letters: one row per role, two
     *   segments each (the role, and the role of the peg it becomes), each in its role's colour.
     * @property firstMoves the first recipe's moves, one row per step (`<step>: <from> -> <to>`,
     *   empty past its end), as segments with each peg number in its colour.
     * @property secondMoves the second recipe's moves, one row per step, as coloured segments; a
     *   step whose moves differ under the renaming ends in `  *`.
     * @property steps each step renamed beside the second recipe's move, as coloured segments:
     *   the line shown under the lists for the selected step.
     * @property summary the line counting the steps that differ.
     * @property differing how many steps differ (each is marked `*`).
     */
    data class Compared(
        val renaming: List<Int>,
        val heading: String,
        val renamingRows: List<List<ComparisonSegment>>,
        val bindingRows: List<List<ComparisonSegment>>,
        val rebindingRows: List<List<ComparisonSegment>>,
        val firstMoves: List<List<ComparisonSegment>>,
        val secondMoves: List<List<ComparisonSegment>>,
        val steps: List<List<ComparisonSegment>>,
        val summary: String,
        val differing: Int,
        override val lines: List<String>,
    ) : CompareResult
}
