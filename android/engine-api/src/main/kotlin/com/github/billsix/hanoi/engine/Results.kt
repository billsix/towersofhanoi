package com.github.billsix.hanoi.engine

/** Whether the current game is won. */
sealed interface WinState {
    /** At least one disc is not yet on the goal peg. */
    data object InProgress : WinState

    /**
     * Every disc is on the goal peg.
     *
     * @property moveCount how many moves the game has taken.
     * @property optimalMoveCount the fewest moves possible, `2^discCount - 1`.
     * @property firstWinOfSession whether this is the first win since the engine was created.
     * @property celebrationLines the congratulation and the result against the optimum; on
     *   the first win of the session also the lines that teach what recipes are; in a game
     *   that is not from peg 1 to peg 3, instead of those, the line saying recipes are saved
     *   only from such a game.
     */
    data class Won(
        val moveCount: Int,
        val optimalMoveCount: Int,
        val firstWinOfSession: Boolean,
        val celebrationLines: List<String>,
    ) : WinState
}

/** Why a move was refused. */
enum class MoveRejection {
    /** A label is not 1, 2 or 3. */
    LABEL_OUT_OF_RANGE,

    /** The from-label and the to-label are the same. */
    SAME_PEG,

    /** The from-peg holds no disc. */
    SOURCE_EMPTY,

    /** The disc would land on a smaller one. */
    LARGER_ON_SMALLER,
}

/** The outcome of [HanoiEngine.move]. */
sealed interface MoveResult {
    /**
     * The move was made and recorded.
     *
     * @property physicalMove the move in physical peg numbers, as the history holds it.
     * @property rebinding how the typed labels mapped onto the physical pegs; `null` under the
     *   default labelling, where labels and pegs coincide.
     * @property winState the win state after the move.
     */
    data class Moved(
        val physicalMove: Move,
        val rebinding: RebindingView?,
        val winState: WinState,
    ) : MoveResult

    /**
     * The move was refused and the game is unchanged.
     *
     * @property reason which rule refused it.
     * @property message the sentence to show the player.
     */
    data class Rejected(val reason: MoveRejection, val message: String) : MoveResult
}

/**
 * The outcome of [HanoiEngine.runCommand].
 *
 * @property lines the command's output lines. For a move they are empty on success and hold
 *   the rejection sentence otherwise.
 * @property teachingLines after a successful move under a non-default labelling, the
 *   three-column rebinding table for that move; empty otherwise. A text interface prints them
 *   after [lines].
 * @property quit whether the command asked to leave the game.
 */
data class CommandResult(
    val lines: List<String>,
    val teachingLines: List<String>,
    val quit: Boolean,
)
