package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.BoardState
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe

/** The panes beside the board. A phone shows one at a time; a tablet shows all three. */
enum class Pane {
    /** The move history of the current game. */
    HISTORY,

    /** The saved recipes, with save, view and apply. */
    RECIPES,

    /** The recipe steps or the three-panel rebinding view. */
    REBINDING,
}

/** The one-line feedback under the board. The activity turns it into text. */
sealed interface Status {
    /** Nothing happened yet; the how-to-move hint is shown. */
    data object Idle : Status

    /** The peg labelled [label] is picked as the source; the next tap is the destination. */
    data class FromSelected(val label: Int) : Status

    /** A disc went from the peg labelled [fromLabel] to the peg labelled [toLabel]. */
    data class Moved(val fromLabel: Int, val toLabel: Int) : Status

    /**
     * A line worded by the engine: a rejection reason, a relabel or save confirmation, a
     * win result.
     *
     * @property text the engine line, shown unchanged.
     * @property isError whether the line reports a refused action.
     */
    data class EngineMessage(val text: String, val isError: Boolean) : Status

    /** The board shows the game after [count] of its [total] moves. */
    data class Reviewing(val count: Int, val total: Int) : Status

    /** While reviewing, an empty peg labelled [label] was tapped as the source. */
    data class EmptyPegInReview(val label: Int) : Status

    /** The recipe [name], of [moveCount] moves, was replayed in full. */
    data class Applied(val name: String, val moveCount: Int) : Status

    /** The board shown is solved, so it takes no move. */
    data object Solved : Status

    /** A relabel or recipe action was tried before the first win of the session. */
    data object LockedUntilFirstWin : Status
}

/** What a [Detail] in the rebinding pane is about; the activity picks the title by it. */
enum class DetailKind {
    /** The single move just made under a relabelling. */
    MOVE_REBINDING,

    /** A recipe just applied under a relabelling. */
    APPLY_REBINDING,

    /** A recipe looked at, not applied, under a relabelling. */
    VIEW_REBINDING,

    /** A recipe looked at under the default labelling: its steps. */
    VIEW_STEPS,

    /** A recipe just applied under the default labelling: the engine log. */
    APPLY_LOG,
}

/**
 * One row of the rebinding table: the same move on both sides.
 *
 * @property number the position of the move, from 1.
 * @property labelMove the move in labels.
 * @property reboundMove the move on the physical pegs.
 */
data class RebindingRow(val number: Int, val labelMove: Move, val reboundMove: Move)

/** The content of the rebinding pane. */
sealed interface Detail {
    /** Nothing to show yet. */
    data object None : Detail

    /**
     * Plain lines for a fixed-width font.
     *
     * @property kind what the lines are.
     * @property recipeName the recipe they belong to.
     * @property lines the lines, top first.
     */
    data class Lines(
        val kind: DetailKind,
        val recipeName: String,
        val lines: List<String>,
    ) : Detail

    /**
     * The three-panel rebinding view: label moves, the label-to-peg key, rebound moves.
     *
     * @property kind what the table is about.
     * @property recipeName the recipe, or `null` for a single move.
     * @property leftHeader the engine heading of the label-move column, or `null` when the
     *   table was not made by the engine and the activity uses its own.
     * @property rows the moves, both sides of each in one row.
     * @property bindings the key, one entry per label.
     * @property selectedRow the index in [rows] of the selected move, or `null`.
     * @property stoppedMessage why an apply stopped early, or `null`.
     */
    data class Rebinding(
        val kind: DetailKind,
        val recipeName: String?,
        val leftHeader: String?,
        val rows: List<RebindingRow>,
        val bindings: List<Binding>,
        val selectedRow: Int?,
        val stoppedMessage: String?,
    ) : Detail {
        /** The labels whose key entries are marked: the two the selected move uses. */
        val markedLabels: Set<Int>
            get() {
                val row: RebindingRow = selectedRow?.let(rows::getOrNull) ?: return emptySet()
                return setOf(row.labelMove.from, row.labelMove.to)
            }
    }
}

/** An action held back until the player agrees to drop the moves after the reviewed one. */
sealed interface PendingAction {
    /** A move between two labels. */
    data class MoveDisc(val fromLabel: Int, val toLabel: Int) : PendingAction

    /** Applying the recipe [name]. */
    data class ApplyRecipe(val name: String) : PendingAction
}

/**
 * A new game as chosen: [discCount] discs from peg [startPeg] to peg [goalPeg] (peg numbers).
 */
data class NewGame(val discCount: Int, val startPeg: Int = 1, val goalPeg: Int = 3)

/** The dialog that is open, if any. At most one is open at a time. */
sealed interface DialogState {
    /** The onboarding text. */
    data class HowToPlay(val text: String) : DialogState

    /**
     * The new-game chooser: the disc count and the start and goal pegs (feature-spec §4.1).
     *
     * @property current the disc count it starts at.
     * @property minimum the fewest discs offered.
     * @property maximum the most discs offered.
     * @property startPeg the start peg number it starts at (1 by default).
     * @property goalPeg the goal peg number it starts at (3 by default).
     * @property reason why the last choice was refused (the same peg twice), or `null`.
     */
    data class ChooseDiscCount(
        val current: Int,
        val minimum: Int,
        val maximum: Int,
        val startPeg: Int = 1,
        val goalPeg: Int = 3,
        val reason: String? = null,
    ) : DialogState

    /** "Save your solution before starting over?", before the new game [pending]. */
    data class OfferSave(val pending: NewGame) : DialogState

    /**
     * The recipe-name prompt.
     *
     * @property defaultName the name the field starts with, `solve-<N>`.
     * @property pending the new game that follows the save, or `null` when the save was asked
     *   for on its own.
     */
    data class NameRecipe(val defaultName: String, val pending: NewGame?) : DialogState

    /**
     * "Continue from move [keep]?", asked when a move or an apply is made while reviewing.
     *
     * @property keep how many moves stay.
     * @property total how many moves the game has.
     * @property pending what is done after a yes.
     */
    data class ConfirmTruncate(
        val keep: Int,
        val total: Int,
        val pending: PendingAction,
    ) : DialogState

    /**
     * A win: the congratulation and the result, plus what recipes are on the first win
     * of the session.
     */
    data class Win(val lines: List<String>) : DialogState

    /**
     * Two saved recipes side by side (feature-spec §4.12).
     *
     * @property names the saved recipe names to choose from, at least two.
     * @property first the recipe on the left.
     * @property second the recipe on the right.
     * @property result the engine's comparison of the two, or why there is none.
     */
    data class CompareRecipes(
        val names: List<String>,
        val first: String,
        val second: String,
        val result: CompareResult,
    ) : DialogState
}

/**
 * Everything the screen shows, as plain data.
 *
 * @property board the board on screen: the live game, or the reviewed position.
 * @property selectedPeg the physical number of the peg picked as the source, or `null`.
 * @property targetPegs the physical numbers of the pegs the picked disc may go to.
 * @property boardSolved whether [board] has every disc on the goal peg.
 * @property discCount the disc count of the current game.
 * @property goalText the goal line naming the start and goal pegs.
 * @property optimalMoveCount the fewest moves that solve the current game.
 * @property validMovesText the engine line of legal moves, or `null` while reviewing.
 * @property history every move of the current game.
 * @property reviewCount how many moves [board] shows, or `null` for the live game.
 * @property labelling the current labelling.
 * @property tierTwoUnlocked whether relabelling and recipes are offered (a game was won).
 * @property canSave whether the current game can be saved as a recipe now.
 * @property canCompare whether two recipes can be compared now (two are saved, after a win).
 * @property recipes the saved recipes.
 * @property status the feedback line.
 * @property detail the content of the rebinding pane.
 * @property dialog the open dialog, or `null`.
 * @property pane the pane a phone shows.
 */
data class UiState(
    val board: BoardState,
    val selectedPeg: Int?,
    val targetPegs: Set<Int>,
    val boardSolved: Boolean,
    val discCount: Int,
    val goalText: String,
    val optimalMoveCount: Int,
    val validMovesText: String?,
    val history: List<HistoryEntry>,
    val reviewCount: Int?,
    val labelling: Labelling,
    val tierTwoUnlocked: Boolean,
    val canSave: Boolean,
    val canCompare: Boolean,
    val recipes: List<Recipe>,
    val status: Status,
    val detail: Detail,
    val dialog: DialogState?,
    val pane: Pane,
)
