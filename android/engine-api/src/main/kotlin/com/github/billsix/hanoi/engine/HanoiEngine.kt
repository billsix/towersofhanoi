package com.github.billsix.hanoi.engine

/**
 * One hanoi session as an app sees it: the game in progress, the current peg labelling, the
 * move history, and the recipes saved since the engine was created.
 *
 * The contract is `tasks/reference/feature-spec.md`; behaviour and message texts follow the
 * Python package `python/src/hanoigame/`. Everything a user interface shows (sections 4 and 5
 * of the specification) is reachable from here as plain data, so an engine written in another
 * language can stand behind this interface unchanged.
 *
 * Pegs and labels are numbered from 1. A *peg number* names a physical peg (1 is the default
 * start peg, 3 the default goal peg; [newGame] can choose others); a *label* is the number the player sees on a peg under the current
 * [labelling]. Moves in the history and in recipes are in peg numbers ("default-label space").
 *
 * An engine is not thread-safe; call it from one thread.
 */
interface HanoiEngine {
    /** The number of discs the current game started with. */
    val discCount: Int

    /** The peg number the current game's discs started on (1 unless [newGame] chose another). */
    val startPeg: Int

    /** The peg number the current game is won on (3 unless [newGame] chose another). */
    val goalPeg: Int

    /** The goal line naming both pegs: `Goal: move all 3 discs from peg 1 to peg 3`. */
    val goalText: String

    /** The labelling the pegs currently wear; [Labelling.ONE_TWO_THREE] after [newGame]. */
    val labelling: Labelling

    /** The board of the current game under the current labelling. */
    val board: BoardState

    /** How many moves have been made in the current game. */
    val moveCount: Int

    /** The fewest moves that solve the current game: `2^discCount - 1`. */
    val optimalMoveCount: Int

    /** The currently legal moves in the current labels, sorted by from-label then to-label. */
    val validMoves: List<Move>

    /** [validMoves] as one display line: `Valid moves: 1 -> 2, 1 -> 3` or `No valid moves.` */
    val validMovesText: String

    /** Whether the current game is won, with the celebration wording when it is. */
    val winState: WinState

    /**
     * Whether any game has been won since this engine was created. Relabelling and recipe
     * saving are offered to the player from the first win on (the specification's tier 2).
     */
    val hasWonThisSession: Boolean

    /** Every move of the current game in order, in peg numbers; empty after [newGame]. */
    val history: List<HistoryEntry>

    /** The saved recipes, sorted by name. */
    val recipes: List<Recipe>

    /** The name a save prompt is prefilled with: `solve-<discCount>-<startPeg>to<goalPeg>`. */
    val defaultRecipeName: String

    /** The "How to play" text: the goal, the two rules and the relabelling method. */
    val howToPlayText: String

    /**
     * Starts a fresh game: all discs on [startPeg], won when they are all on [goalPeg], the
     * default labelling, an empty history. The pegs keep their places: start peg 2 stacks the
     * discs on the centre peg. Saved recipes and [hasWonThisSession] are kept.
     *
     * @param discCount the number of discs, from 1 to 30.
     * @param startPeg the peg number the discs start on.
     * @param goalPeg the peg number they must all reach; not [startPeg].
     * @throws IllegalArgumentException if [discCount] is outside that range, or the pegs are not
     *   two different pegs of 1, 2 and 3 (the message is the reason to show the player).
     */
    fun newGame(discCount: Int, startPeg: Int = 1, goalPeg: Int = 3)

    /**
     * Moves the top disc from the peg labelled [fromLabel] to the peg labelled [toLabel], if
     * that is legal, and records the move in the history.
     *
     * @return [MoveResult.Moved], or [MoveResult.Rejected] with the reason; the game is
     *   unchanged when rejected.
     */
    fun move(fromLabel: Int, toLabel: Int): MoveResult

    /**
     * Sets the current labelling. No disc moves.
     *
     * @return the confirmation line, e.g. `Relabelled: physical pegs 1,2,3 now show as 1,3,2.`
     */
    fun relabel(labelling: Labelling): String

    /**
     * The board as it was after the first [moveCount] moves of the current game, under the
     * current labelling. The game itself is unchanged.
     *
     * @param moveCount how many moves to replay; clamped to `0..history.size`.
     */
    fun boardAfter(moveCount: Int): BoardState

    /**
     * Continues the current game from an earlier point: drops every move after the first
     * [moveCount]. A won game becomes unwon if the win came later.
     *
     * @param moveCount how many moves to keep; clamped to `0..history.size`.
     */
    fun truncateTo(moveCount: Int)

    /**
     * Saves the current game's moves as a recipe named [name], replacing a recipe of the same
     * name. The engine does not check that the game is won; a user interface offers this only
     * when [winState] is [WinState.Won]. The recipe records the game's start and goal pegs.
     */
    fun saveRecipe(name: String): SaveResult

    /** The saved recipe named [name], or `null` when there is none. */
    fun recipe(name: String): Recipe?

    /**
     * Replays the recipe named [name]: each of its moves is read as a pair of labels under the
     * current labelling and made on the board, stopping at the first illegal one. Every move
     * made is recorded in the history.
     */
    fun applyRecipe(name: String): ApplyResult

    /**
     * Sets the recipes named [first] and [second] side by side (feature-spec §4.12): the first
     * recipe's moves, the same moves with the pegs renamed so its start and goal pegs become the
     * second recipe's, and the second recipe's moves, marking each step that differs.
     *
     * @return [CompareResult.Compared], or [CompareResult.NotFound] for a name that is not
     *   saved, or [CompareResult.Refused] when the disc counts differ.
     */
    fun compareRecipes(first: String, second: String): CompareResult

    /**
     * Parses one line of the text command grammar (`1 -> 3`, `relabel 1 3 2`, `apply <name>`,
     * `show <name>`, `compare <a> <b>`, `list`, `history`, `help`, `quit`, ...) and runs it.
     * Never throws: input that does not parse comes back as a message line.
     */
    fun runCommand(line: String): CommandResult

    /**
     * Tab-completion candidates for the word [text] within the whole input line [buffer]:
     * command verbs on the first word, saved recipe names after `apply `, `show ` or
     * `compare `.
     */
    fun completions(buffer: String, text: String): List<String>
}
