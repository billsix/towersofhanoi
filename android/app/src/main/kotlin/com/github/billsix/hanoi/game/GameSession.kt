package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.ApplyResult
import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.BoardState
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.MoveResult
import com.github.billsix.hanoi.engine.PegState
import com.github.billsix.hanoi.engine.RebindingView
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.engine.SaveResult
import com.github.billsix.hanoi.engine.WinState

/**
 * The screen logic of the app over one [HanoiEngine]: tap-to-move selection, history
 * review, the dialogs and their order, the save offer at the new-game boundary, and which
 * features are offered before and after the first win.
 *
 * It holds no Android type. Every method that changes what the screen shows calls
 * [onChange]; [state] is the whole screen as data. Call it from one thread.
 *
 * @param engine the engine to play on. Relabelling and recipes are offered from the moment
 *   [HanoiEngine.hasWonThisSession] is true.
 */
class GameSession(private val engine: HanoiEngine) {
    /** Called after every change of [state]; `null` when nobody listens. */
    var onChange: (() -> Unit)? = null

    private var selectedPeg: Int? = null
    private var reviewCount: Int? = null
    private var solutionSaved: Boolean = false
    private var wonViaApply: Boolean = false
    private var status: Status = Status.Idle
    private var detail: Detail = Detail.None
    private var dialog: DialogState? = null
    private var pane: Pane = Pane.HISTORY

    /** The whole screen as data, computed from the engine and this session. */
    val state: UiState
        get() {
            val shown: BoardState = shownBoard()
            val live: Boolean = reviewCount == null
            return UiState(
                board = shown,
                selectedPeg = selectedPeg,
                targetPegs = targetPegs(shown),
                boardSolved = isSolved(shown),
                discCount = engine.discCount,
                goalText = engine.goalText,
                optimalMoveCount = engine.optimalMoveCount,
                validMovesText = if (live) engine.validMovesText else null,
                history = engine.history,
                reviewCount = reviewCount,
                labelling = engine.labelling,
                tierTwoUnlocked = engine.hasWonThisSession,
                canSave = canSave(),
                canCompare = canCompare(),
                recipes = engine.recipes,
                status = status,
                detail = detail,
                dialog = dialog,
                pane = pane,
            )
        }

    /**
     * A tap on the physical peg [pegNumber] (1 to 3). The first tap picks the source peg,
     * a tap on the same peg puts the disc back, and a tap on another peg makes the move
     * through the engine. An empty source and an illegal move show the engine reason. While
     * a past move is reviewed, the move first asks to drop the later moves.
     */
    fun tapPeg(pegNumber: Int) {
        if (dialog != null) {
            return
        }
        val shown: BoardState = shownBoard()
        val peg: PegState = shown.pegs.firstOrNull { it.number == pegNumber } ?: return
        val source: PegState? = shown.pegs.firstOrNull { it.number == selectedPeg }
        selectedPeg = null
        if (isSolved(shown)) {
            status = Status.Solved
        } else if (source == null) {
            pickSource(shown, peg)
        } else if (source.number == peg.number) {
            status = Status.Idle
        } else {
            requestAction(PendingAction.MoveDisc(source.label, peg.label))
        }
        changed()
    }

    /**
     * The keyboard move: [label] (1 to 3) names a peg by its current label and acts as a
     * tap on that peg.
     */
    fun tapLabel(label: Int) {
        val peg: PegState = shownBoard().pegs.firstOrNull { it.label == label } ?: return
        tapPeg(peg.number)
    }

    /** Puts a picked disc back without moving it. */
    fun cancelSelection() {
        if (selectedPeg != null) {
            selectedPeg = null
            status = Status.Idle
            changed()
        }
    }

    /**
     * Sets the peg labelling. Before the first win of the session it does nothing but say
     * so. The rebinding pane is cleared when it showed a table of the previous labelling.
     */
    fun relabel(labelling: Labelling) {
        if (dialog != null) {
            return
        }
        selectedPeg = null
        if (!engine.hasWonThisSession) {
            status = Status.LockedUntilFirstWin
        } else {
            status = Status.EngineMessage(engine.relabel(labelling), isError = false)
            if (detail is Detail.Rebinding) {
                detail = Detail.None
            }
        }
        changed()
    }

    /**
     * Shows the board as it was after move [moveNumber] of the history. The last move is
     * the live game, so choosing it leaves review.
     */
    fun reviewMove(moveNumber: Int) {
        if (dialog != null) {
            return
        }
        val total: Int = engine.history.size
        val count: Int? = if (moveNumber in 1 until total) moveNumber else null
        selectedPeg = null
        reviewCount = count
        status = if (count == null) Status.Idle else Status.Reviewing(count, total)
        changed()
    }

    /** Leaves review and shows the live game. */
    fun backToCurrent() {
        if (dialog == null && reviewCount != null) {
            selectedPeg = null
            reviewCount = null
            status = Status.Idle
            changed()
        }
    }

    /** Opens the disc-count chooser of a new game. */
    fun requestNewGame() {
        if (dialog == null) {
            dialog =
                DialogState.ChooseDiscCount(
                    engine.discCount,
                    MIN_DISC_COUNT,
                    MAX_DISC_COUNT,
                    engine.startPeg,
                    engine.goalPeg,
                )
            changed()
        }
    }

    /**
     * Starts over with the current disc count and pegs, offering the save first when it is
     * due.
     */
    fun restartSameSize() {
        if (dialog == null) {
            leaveForNewGame(NewGame(engine.discCount, engine.startPeg, engine.goalPeg))
            changed()
        }
    }

    /**
     * The answer of the new-game chooser: a new game of [discCount] discs from peg [startPeg]
     * to peg [goalPeg]. The same peg twice keeps the chooser open with the reason.
     */
    fun chooseDiscCount(discCount: Int, startPeg: Int = 1, goalPeg: Int = 3) {
        val chooser: DialogState.ChooseDiscCount = dialog as? DialogState.ChooseDiscCount ?: return
        val discs: Int = discCount.coerceIn(MIN_DISC_COUNT, MAX_DISC_COUNT)
        val reason: String? =
            when {
                startPeg !in 1..3 || goalPeg !in 1..3 -> "Pegs are numbered 1, 2 and 3."
                startPeg == goalPeg -> "The start and goal pegs must be different pegs."
                else -> null
            }
        dialog =
            if (reason == null) {
                null
            } else {
                chooser.copy(current = discs, startPeg = startPeg, goalPeg = goalPeg, reason = reason)
            }
        if (reason == null) {
            leaveForNewGame(NewGame(discs, startPeg, goalPeg))
        }
        changed()
    }

    /**
     * The answer to "save your solution before starting over?": with [save] the name
     * prompt opens and the new game follows it; without, the new game starts at once.
     */
    fun answerOfferSave(save: Boolean) {
        val offer: DialogState.OfferSave = dialog as? DialogState.OfferSave ?: return
        if (save) {
            dialog = DialogState.NameRecipe(engine.defaultRecipeName, offer.pending)
        } else {
            startNewGame(offer.pending)
        }
        changed()
    }

    /** Opens the comparison of the first two saved recipes, when two are saved. */
    fun openCompare() {
        if (dialog == null && canCompare()) {
            val names: List<String> = engine.recipes.map { recipe: Recipe -> recipe.name }
            dialog = compareDialog(names, names[0], names[1])
            changed()
        }
    }

    /** Sets the recipes [first] and [second] side by side in the open comparison. */
    fun chooseCompared(first: String, second: String) {
        val open: DialogState.CompareRecipes = dialog as? DialogState.CompareRecipes ?: return
        if (open.first != first || open.second != second) {
            dialog = compareDialog(open.names, first, second)
            changed()
        }
    }

    /** The comparison dialog of [first] and [second], chosen from [names]. */
    private fun compareDialog(names: List<String>, first: String, second: String): DialogState.CompareRecipes =
        DialogState.CompareRecipes(names, first, second, engine.compareRecipes(first, second))

    /** Opens the recipe-name prompt for the game on screen, when it can be saved. */
    fun requestSave() {
        if (dialog == null && canSave()) {
            dialog = DialogState.NameRecipe(engine.defaultRecipeName, pending = null)
            changed()
        }
    }

    /**
     * The answer of the name prompt: saves the current game as the recipe [name], trimmed,
     * and starts the new game the prompt was holding back, if any. A blank name saves
     * nothing, starts nothing and closes the prompt.
     */
    fun confirmRecipeName(name: String) {
        val prompt: DialogState.NameRecipe = dialog as? DialogState.NameRecipe ?: return
        val trimmed: String = name.trim()
        if (trimmed.isEmpty()) {
            dismissDialog()
            return
        }
        val result: SaveResult = engine.saveRecipe(trimmed)
        solutionSaved = true
        dialog = null
        val pending: NewGame? = prompt.pending
        if (pending != null) {
            startNewGame(pending)
        }
        status = Status.EngineMessage(result.message, isError = false)
        changed()
    }

    /**
     * The yes of "continue from move k?": drops the later moves, leaves review, and does
     * the action that was held back.
     */
    fun confirmTruncate() {
        val confirm: DialogState.ConfirmTruncate = dialog as? DialogState.ConfirmTruncate ?: return
        dialog = null
        engine.truncateTo(confirm.keep)
        reviewCount = null
        solutionSaved = false
        wonViaApply = false
        perform(confirm.pending)
        changed()
    }

    /**
     * Closes the open dialog without acting on it. A held-back new game, move or apply is
     * dropped, and a review stays in review.
     */
    fun dismissDialog() {
        if (dialog != null) {
            dialog = null
            changed()
        }
    }

    /** Opens the "How to play" dialog. */
    fun showHowToPlay() {
        if (dialog == null) {
            dialog = DialogState.HowToPlay(engine.howToPlayText)
            changed()
        }
    }

    /**
     * Shows the saved recipe [name] in the rebinding pane without applying it: its steps
     * under the default labelling, the three-panel rebinding view under any other.
     */
    fun viewRecipe(name: String) {
        if (dialog != null || !engine.hasWonThisSession) {
            return
        }
        val recipe: Recipe = engine.recipe(name) ?: return
        val labelling: Labelling = engine.labelling
        detail =
            if (labelling == Labelling.ONE_TWO_THREE) {
                Detail.Lines(DetailKind.VIEW_STEPS, recipe.name, stepLines(recipe.moves))
            } else {
                Detail.Rebinding(
                    kind = DetailKind.VIEW_REBINDING,
                    recipeName = recipe.name,
                    leftHeader = null,
                    rows = rebindingRows(recipe.moves, recipe.moves.map { pegMove(it, labelling) }),
                    bindings = bindings(labelling),
                    selectedRow = null,
                    stoppedMessage = null,
                )
            }
        pane = Pane.REBINDING
        changed()
    }

    /**
     * Replays the saved recipe [name] under the current labelling and shows the result in
     * the rebinding pane. While a past move is reviewed, it first asks to drop the later
     * moves.
     */
    fun applyRecipe(name: String) {
        if (dialog != null || !engine.hasWonThisSession) {
            return
        }
        selectedPeg = null
        requestAction(PendingAction.ApplyRecipe(name))
        changed()
    }

    /**
     * Selects row [index] of the rebinding table, which marks the two key entries its move
     * uses; the same row again clears the selection.
     */
    fun selectRebindingRow(index: Int) {
        val table: Detail.Rebinding = detail as? Detail.Rebinding ?: return
        if (index !in table.rows.indices) {
            return
        }
        detail = table.copy(selectedRow = if (table.selectedRow == index) null else index)
        changed()
    }

    /** Chooses the pane a phone shows. */
    fun selectPane(newPane: Pane) {
        if (pane != newPane) {
            pane = newPane
            changed()
        }
    }

    /** What is needed to rebuild this session in a fresh engine after the process ends. */
    fun snapshot(): SavedGame =
        SavedGame(
            discCount = engine.discCount,
            startPeg = engine.startPeg,
            goalPeg = engine.goalPeg,
            labelling = engine.labelling,
            moves = engine.history.map { entry: HistoryEntry -> entry.move },
            recipes = engine.recipes,
            hasWon = engine.hasWonThisSession,
            reviewCount = reviewCount,
            solutionSaved = solutionSaved,
            wonViaApply = wonViaApply,
            pane = pane,
        )

    /**
     * Takes the session-side fields of [saved]; the engine is expected to hold its game
     * already. A review count outside the history is dropped.
     */
    internal fun adopt(saved: SavedGame) {
        val total: Int = engine.history.size
        reviewCount = saved.reviewCount?.takeIf { it in 1 until total }
        solutionSaved = saved.solutionSaved
        wonViaApply = saved.wonViaApply
        pane = saved.pane
        status = reviewCount?.let { count: Int -> Status.Reviewing(count, total) } ?: Status.Idle
    }

    private fun changed() {
        onChange?.invoke()
    }

    private fun shownBoard(): BoardState {
        val count: Int = reviewCount ?: return engine.board
        return engine.boardAfter(count)
    }

    private fun isSolved(board: BoardState): Boolean =
        board.pegs.getOrNull(engine.goalPeg - 1)?.discs?.size == board.discCount

    /** A won game from any pegs can be saved (feature-spec §4.1), except while reviewing. */
    private fun canSave(): Boolean = reviewCount == null && engine.winState is WinState.Won

    private fun canCompare(): Boolean = engine.hasWonThisSession && engine.recipes.size >= 2

    /** The pegs the disc on the picked peg may go to; empty with no pick or in review. */
    private fun targetPegs(shown: BoardState): Set<Int> {
        val source: PegState = shown.pegs.firstOrNull { it.number == selectedPeg } ?: return emptySet()
        if (reviewCount != null) {
            return emptySet()
        }
        val labels: List<Int> = engine.validMoves.filter { it.from == source.label }.map { it.to }
        return shown.pegs.filter { it.label in labels }.map { it.number }.toSet()
    }

    /** The first tap of a move, on [peg] of the board [shown]. */
    private fun pickSource(shown: BoardState, peg: PegState) {
        if (peg.discs.isNotEmpty()) {
            selectedPeg = peg.number
            status = Status.FromSelected(peg.label)
        } else if (reviewCount != null) {
            status = Status.EmptyPegInReview(peg.label)
        } else {
            // The live peg is empty, so the engine refuses this move whatever the
            // destination; asking it yields the engine wording of the reason.
            val other: PegState = shown.pegs.first { it.number != peg.number }
            showMoveResult(peg.label, other.label, engine.move(peg.label, other.label), wasWon = false)
        }
    }

    /** Does [action] now, or asks to drop the later moves first while reviewing. */
    private fun requestAction(action: PendingAction) {
        val keep: Int? = reviewCount
        if (keep == null) {
            perform(action)
        } else {
            dialog = DialogState.ConfirmTruncate(keep, engine.history.size, action)
        }
    }

    private fun perform(action: PendingAction) {
        val wasWon: Boolean = engine.winState is WinState.Won
        when (action) {
            is PendingAction.MoveDisc ->
                showMoveResult(
                    action.fromLabel,
                    action.toLabel,
                    engine.move(action.fromLabel, action.toLabel),
                    wasWon,
                )
            is PendingAction.ApplyRecipe -> showApplyResult(engine.applyRecipe(action.name), wasWon)
        }
    }

    private fun showMoveResult(fromLabel: Int, toLabel: Int, result: MoveResult, wasWon: Boolean) {
        when (result) {
            is MoveResult.Rejected -> status = Status.EngineMessage(result.message, isError = true)
            is MoveResult.Moved -> {
                solutionSaved = false
                wonViaApply = false
                status = Status.Moved(fromLabel, toLabel)
                val view: RebindingView? = result.rebinding
                if (view != null) {
                    detail = rebindingDetail(DetailKind.MOVE_REBINDING, null, view, null)
                }
                celebrate(result.winState, wasWon)
            }
        }
    }

    private fun showApplyResult(result: ApplyResult, wasWon: Boolean) {
        when (result) {
            is ApplyResult.NotFound ->
                status = Status.EngineMessage(result.lines.lastOrNull().orEmpty(), isError = true)
            is ApplyResult.Applied -> {
                if (result.appliedMoves.isNotEmpty()) {
                    solutionSaved = false
                    wonViaApply = result.winState is WinState.Won
                }
                val name: String = result.recipe.name
                val stopped: String? = result.stoppedMessage
                val view: RebindingView? = result.rebinding
                detail =
                    if (view == null) {
                        Detail.Lines(DetailKind.APPLY_LOG, name, result.lines)
                    } else {
                        rebindingDetail(DetailKind.APPLY_REBINDING, name, view, stopped)
                    }
                pane = Pane.REBINDING
                status =
                    if (stopped == null) {
                        Status.Applied(name, result.recipe.moves.size)
                    } else {
                        Status.EngineMessage(stopped, isError = true)
                    }
                celebrate(result.winState, wasWon)
            }
        }
    }

    /**
     * On a game that has just become won: the result goes to the status line, and every
     * win opens the win dialog (the recipe teaching in it on the first win of the
     * session only). The rebinding pane of a relabelled winning move stays on screen
     * behind it.
     */
    private fun celebrate(winState: WinState, wasWon: Boolean) {
        when (winState) {
            WinState.InProgress -> Unit
            is WinState.Won ->
                if (!wasWon) {
                    val lines: List<String> = winState.celebrationLines
                    status = Status.EngineMessage(lines.take(2).joinToString(" "), isError = false)
                    dialog = DialogState.Win(lines)
                }
        }
    }

    /** Offers the save when it is due, else starts the new game [next]. */
    private fun leaveForNewGame(next: NewGame) {
        val saveIsDue: Boolean =
            engine.winState is WinState.Won && !wonViaApply && !solutionSaved
        if (saveIsDue) {
            dialog = DialogState.OfferSave(next)
        } else {
            startNewGame(next)
        }
    }

    private fun startNewGame(next: NewGame) {
        engine.newGame(next.discCount, next.startPeg, next.goalPeg)
        selectedPeg = null
        reviewCount = null
        solutionSaved = false
        wonViaApply = false
        status = Status.Idle
        detail = Detail.None
        dialog = null
    }

    private fun rebindingDetail(
        kind: DetailKind,
        recipeName: String?,
        view: RebindingView,
        stoppedMessage: String?,
    ): Detail.Rebinding =
        Detail.Rebinding(
            kind = kind,
            recipeName = recipeName,
            leftHeader = view.leftHeader,
            rows = rebindingRows(view.labelMoves, view.reboundMoves),
            bindings = view.bindings,
            selectedRow = null,
            stoppedMessage = stoppedMessage,
        )

    /** The limits of the disc-count chooser. */
    companion object {
        /** The fewest discs a game can be started with. */
        const val MIN_DISC_COUNT: Int = 1

        /** The most discs the chooser offers; the board stays readable up to here. */
        const val MAX_DISC_COUNT: Int = 10

        /** The disc count of the game the app opens with. */
        const val DEFAULT_DISC_COUNT: Int = 3

        /** The key under [labelling]: for each label 1, 2, 3 the physical peg wearing it. */
        internal fun bindings(labelling: Labelling): List<Binding> =
            (1..3).map { label: Int -> Binding(label, labelling.labels.indexOf(label) + 1) }

        /** [labelMove] on the physical pegs under [labelling]. */
        internal fun pegMove(labelMove: Move, labelling: Labelling): Move =
            Move(
                labelling.labels.indexOf(labelMove.from) + 1,
                labelling.labels.indexOf(labelMove.to) + 1,
            )

        private fun rebindingRows(labelMoves: List<Move>, reboundMoves: List<Move>): List<RebindingRow> =
            labelMoves.zip(reboundMoves).mapIndexed { index: Int, pair: Pair<Move, Move> ->
                RebindingRow(index + 1, pair.first, pair.second)
            }

        private fun stepLines(moves: List<Move>): List<String> =
            moves.mapIndexed { index: Int, move: Move -> "${index + 1}. ${move.from} -> ${move.to}" }
    }
}
