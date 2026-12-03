package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.ApplyResult
import com.github.billsix.hanoi.engine.BoardState
import com.github.billsix.hanoi.engine.CommandResult
import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.MoveRejection
import com.github.billsix.hanoi.engine.MoveResult
import com.github.billsix.hanoi.engine.PegState
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.engine.SaveResult
import com.github.billsix.hanoi.engine.WinState
import java.math.BigInteger

/**
 * The hanoi engine written in Kotlin: a port of the Python package `python/src/hanoigame/`
 * (model, presenter, command grammar, dispatcher, recipes) behind [HanoiEngine].
 *
 * @param discCount the disc count of the first game, from 1 to 30.
 * @throws IllegalArgumentException if [discCount] is outside that range.
 */
class KotlinHanoiEngine(discCount: Int) : HanoiEngine {
    private val registry: RecipeRegistry = RecipeRegistry()
    private var session: GameSession = GameSession(checkedDiscCount(discCount), registry)

    /** Whether the current win is the session's first; `null` while the game is not won. */
    private var currentWinIsFirst: Boolean? = null

    override var hasWonThisSession: Boolean = false
        private set

    override val discCount: Int
        get() = session.discCount

    override val startPeg: Int
        get() = session.game.startPeg + 1

    override val goalPeg: Int
        get() = session.game.goalPeg + 1

    override val goalText: String
        get() = formatGoal(discCount, session.game.startPeg, session.game.goalPeg)

    override val labelling: Labelling
        get() = session.labelling

    override val board: BoardState
        get() = boardOf(session.game)

    override val moveCount: Int
        get() = session.currentMoves

    override val optimalMoveCount: Int
        get() = session.minMoves()

    override val validMoves: List<Move>
        get() = session.validMoves()

    override val validMovesText: String
        get() = session.validMovesStr()

    override val winState: WinState
        get() {
            val firstWin: Boolean = currentWinIsFirst ?: return WinState.InProgress
            return WinState.Won(
                moveCount = moveCount,
                optimalMoveCount = optimalMoveCount,
                firstWinOfSession = firstWin,
                celebrationLines =
                    formatWinCelebration(
                        discCount,
                        moveCount,
                        optimalMoveCount,
                        firstWin,
                    ),
            )
        }

    override val history: List<HistoryEntry>
        get() {
            val moves: List<Move> = session.recorder.defaultMoves
            return formatMoveTally(moves).mapIndexed { index: Int, text: String ->
                HistoryEntry(index + 1, moves[index], text)
            }
        }

    override val recipes: List<Recipe>
        get() = registry.names().mapNotNull(registry::get)

    override val defaultRecipeName: String
        get() = defaultRecipeName(discCount, session.game.startPeg + 1, session.game.goalPeg + 1)

    override val howToPlayText: String
        get() = HOWTO_TEXT

    override fun newGame(discCount: Int, startPeg: Int, goalPeg: Int) {
        val discs: Int = checkedDiscCount(discCount)
        val reason: String? = startGoalError(startPeg, goalPeg)
        require(reason == null) { reason.orEmpty() }
        session = GameSession(discs, registry, startPeg - 1, goalPeg - 1)
        noteWinState()
    }

    override fun move(fromLabel: Int, toLabel: Int): MoveResult {
        val problem: MoveLabelProblem? =
            moveLabelProblem(BigInteger.valueOf(fromLabel.toLong()), BigInteger.valueOf(toLabel.toLong()))
        if (problem != null) {
            return MoveResult.Rejected(problem.reason, problem.message)
        }
        val command: MoveCmd = MoveCmd(fromLabel, toLabel)
        val outcome: MoveOutcome = session.tryMove(fromLabel, toLabel)
        val message: String = session.moveLines(command, outcome).joinToString("\n")
        return when (outcome) {
            is MoveOutcome.Done -> {
                noteWinState()
                MoveResult.Moved(
                    physicalMove = Move(outcome.towers.fromPeg + 1, outcome.towers.toPeg + 1),
                    rebinding =
                        rebindingView(listOf(Move(fromLabel, toLabel)), labelling, MOVE_LEFT_HEADER),
                    winState = winState,
                )
            }
            MoveOutcome.LabelOutOfRange ->
                MoveResult.Rejected(MoveRejection.LABEL_OUT_OF_RANGE, message)
            MoveOutcome.SourceEmpty -> MoveResult.Rejected(MoveRejection.SOURCE_EMPTY, message)
            is MoveOutcome.LargerOnSmaller ->
                MoveResult.Rejected(MoveRejection.LARGER_ON_SMALLER, message)
            MoveOutcome.Invalid -> MoveResult.Rejected(MoveRejection.SAME_PEG, message)
        }
    }

    override fun relabel(labelling: Labelling): String {
        session.labelling = labelling
        return session.relabelMessage(labelling)
    }

    override fun boardAfter(moveCount: Int): BoardState = boardOf(session.stateAfter(moveCount))

    override fun truncateTo(moveCount: Int) {
        session.truncateTo(moveCount)
        noteWinState()
    }

    override fun saveRecipe(name: String): SaveResult {
        val (recipe: Recipe, overwrote: Boolean) = session.saveRecipe(name)
        return SaveResult(recipe, overwrote, session.saveMessage(name, overwrote))
    }

    override fun recipe(name: String): Recipe? = registry.get(name)

    override fun compareRecipes(first: String, second: String): CompareResult =
        session.compareRecipes(first, second)

    override fun applyRecipe(name: String): ApplyResult {
        val outcome: ApplyOutcome = session.applyRecipe(name)
        val recipe: Recipe = outcome.recipe ?: return ApplyResult.NotFound(name, outcome.lines)
        noteWinState()
        return ApplyResult.Applied(
            recipe = recipe,
            rebinding = rebindingView(recipe.moves, labelling, RECIPE_LEFT_HEADER),
            appliedMoves = outcome.appliedMoves,
            stoppedMessage = outcome.stoppedMessage,
            lines = outcome.lines,
            winState = winState,
        )
    }

    override fun runCommand(line: String): CommandResult {
        val command: Command = parse(line)
        val result: DispatchResult = session.dispatch(command)
        noteWinState()
        return CommandResult(
            lines = result.lines,
            teachingLines = session.moveTeachingLines(command, result),
            quit = result.quit,
        )
    }

    override fun completions(buffer: String, text: String): List<String> =
        completions(buffer, text, registry.names())

    /**
     * Brings the win bookkeeping in step with the board after anything that may have changed
     * it: a game that has just become won is marked as the session's first win or not, and a
     * game that is no longer won forgets its mark.
     */
    private fun noteWinState() {
        if (!session.isWon()) {
            currentWinIsFirst = null
        } else if (currentWinIsFirst == null) {
            currentWinIsFirst = !hasWonThisSession
            hasWonThisSession = true
        }
    }

    /** [game] as a [BoardState] under the current labelling. */
    private fun boardOf(game: HanoiGame): BoardState =
        BoardState(
            discCount = game.discCount,
            labelling = labelling,
            pegs =
                game.towers.mapIndexed { towerIndex: Int, discs: List<Int> ->
                    PegState(towerIndex + 1, labelling.labelOnTower(towerIndex), discs)
                },
            moveCount = game.currentMoves,
            textLines = render(game, labelling),
        )

    private companion object {
        /** The largest disc count whose optimal move count fits an [Int]. */
        const val MAX_DISC_COUNT: Int = 30

        /** [discCount] if a game can have that many discs; throws otherwise. */
        fun checkedDiscCount(discCount: Int): Int {
            require(discCount in 1..MAX_DISC_COUNT) {
                "discCount must be from 1 to $MAX_DISC_COUNT, got $discCount"
            }
            return discCount
        }
    }
}
