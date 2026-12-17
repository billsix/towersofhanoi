package com.github.billsix.hanoi.engine.rust

import com.github.billsix.hanoi.engine.ApplyResult
import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.BoardState
import com.github.billsix.hanoi.engine.CommandResult
import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.ComparisonSegment
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.MoveRejection
import com.github.billsix.hanoi.engine.MoveResult
import com.github.billsix.hanoi.engine.PegState
import com.github.billsix.hanoi.engine.RebindingView
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.engine.SaveResult
import com.github.billsix.hanoi.engine.WinState
import com.github.billsix.hanoi.engine.rust.ffi.ApplyResult as FfiApplyResult
import com.github.billsix.hanoi.engine.rust.ffi.Binding as FfiBinding
import com.github.billsix.hanoi.engine.rust.ffi.BoardState as FfiBoardState
import com.github.billsix.hanoi.engine.rust.ffi.CommandResult as FfiCommandResult
import com.github.billsix.hanoi.engine.rust.ffi.CompareResult as FfiCompareResult
import com.github.billsix.hanoi.engine.rust.ffi.ComparisonSegment as FfiComparisonSegment
import com.github.billsix.hanoi.engine.rust.ffi.Engine as FfiEngine
import com.github.billsix.hanoi.engine.rust.ffi.EngineException as FfiEngineException
import com.github.billsix.hanoi.engine.rust.ffi.HistoryEntry as FfiHistoryEntry
import com.github.billsix.hanoi.engine.rust.ffi.Labelling as FfiLabelling
import com.github.billsix.hanoi.engine.rust.ffi.Move as FfiMove
import com.github.billsix.hanoi.engine.rust.ffi.MoveRejection as FfiMoveRejection
import com.github.billsix.hanoi.engine.rust.ffi.MoveResult as FfiMoveResult
import com.github.billsix.hanoi.engine.rust.ffi.PegState as FfiPegState
import com.github.billsix.hanoi.engine.rust.ffi.RebindingView as FfiRebindingView
import com.github.billsix.hanoi.engine.rust.ffi.Recipe as FfiRecipe
import com.github.billsix.hanoi.engine.rust.ffi.SaveResult as FfiSaveResult
import com.github.billsix.hanoi.engine.rust.ffi.WinState as FfiWinState

/**
 * The hanoi engine written in Rust: the `hanoigame` crate (`rust/hanoigame/`), exported by the
 * wrapper crate `rust/hanoigame-uniffi/` and reached through the Kotlin bindings UniFFI
 * generates from it (the package `com.github.billsix.hanoi.engine.rust.ffi`, written into
 * `build/generated/` by this module's `generateUniffiBindings` task).
 *
 * This class holds no game logic. Each member is one call into the native library
 * `libhanoigame_uniffi.so`, which JNA loads the first time an engine is made, and a
 * translation of the answer from the generated types to the types of the interface.
 *
 * The native session is freed when this object is garbage collected.
 *
 * @param discCount the disc count of the first game, from 1 to 30.
 * @throws IllegalArgumentException if [discCount] is outside that range.
 */
class RustHanoiEngine(discCount: Int) : HanoiEngine {
    private val native: FfiEngine = rejectingBadDiscCounts { FfiEngine(discCount) }

    override val discCount: Int
        get() = native.discCount()

    override val startPeg: Int
        get() = native.startPeg()

    override val goalPeg: Int
        get() = native.goalPeg()

    override val goalText: String
        get() = native.goalText()

    override val labelling: Labelling
        get() = native.labelling().toApi()

    override val board: BoardState
        get() = native.board().toApi()

    override val moveCount: Int
        get() = native.moveCount()

    override val optimalMoveCount: Int
        get() = native.optimalMoveCount()

    override val validMoves: List<Move>
        get() = native.validMoves().map { move: FfiMove -> move.toApi() }

    override val validMovesText: String
        get() = native.validMovesText()

    override val winState: WinState
        get() = native.winState().toApi()

    override val hasWonThisSession: Boolean
        get() = native.hasWonThisSession()

    override val history: List<HistoryEntry>
        get() = native.history().map { entry: FfiHistoryEntry -> entry.toApi() }

    override val recipes: List<Recipe>
        get() = native.recipes().map { recipe: FfiRecipe -> recipe.toApi() }

    override val defaultRecipeName: String
        get() = native.defaultRecipeName()

    override val howToPlayText: String
        get() = native.howToPlayText()

    override fun newGame(discCount: Int, startPeg: Int, goalPeg: Int) {
        rejectingBadDiscCounts { native.newGame(discCount, startPeg, goalPeg) }
    }

    override fun move(fromLabel: Int, toLabel: Int): MoveResult = native.makeMove(fromLabel, toLabel).toApi()

    override fun relabel(labelling: Labelling): String = native.relabel(labelling.toFfi())

    override fun boardAfter(moveCount: Int): BoardState = native.boardAfter(moveCount).toApi()

    override fun truncateTo(moveCount: Int) {
        native.truncateTo(moveCount)
    }

    override fun saveRecipe(name: String): SaveResult = native.saveRecipe(name).toApi()

    override fun recipe(name: String): Recipe? = native.recipe(name)?.toApi()

    override fun applyRecipe(name: String): ApplyResult = native.applyRecipe(name).toApi()

    override fun compareRecipes(first: String, second: String): CompareResult =
        native.compareRecipes(first, second).toApi()

    override fun runCommand(line: String): CommandResult = native.runCommand(line).toApi()

    override fun completions(buffer: String, text: String): List<String> = native.completions(buffer, text)
}

/**
 * Runs [call], turning the native refusal of a disc count or of a start/goal peg pair into the
 * interface's exception.
 */
private fun <T> rejectingBadDiscCounts(call: () -> T): T =
    try {
        call()
    } catch (refusal: FfiEngineException.DiscCountOutOfRange) {
        throw IllegalArgumentException("discCount must be from 1 to 30, got ${refusal.discCount}", refusal)
    } catch (refusal: FfiEngineException.PegsRefused) {
        throw IllegalArgumentException(refusal.reason, refusal)
    }

private fun FfiComparisonSegment.toApi(): ComparisonSegment = ComparisonSegment(text, colourLabel)

private fun FfiCompareResult.toApi(): CompareResult =
    when (this) {
        is FfiCompareResult.NotFound -> CompareResult.NotFound(name, lines)
        is FfiCompareResult.Refused -> CompareResult.Refused(lines)
        is FfiCompareResult.Compared ->
            CompareResult.Compared(
                renaming,
                heading,
                renamingRows.map { row: List<FfiComparisonSegment> -> row.map { it.toApi() } },
                bindingRows.map { row: List<FfiComparisonSegment> -> row.map { it.toApi() } },
                rebindingRows.map { row: List<FfiComparisonSegment> -> row.map { it.toApi() } },
                firstMoves.map { row: List<FfiComparisonSegment> -> row.map { it.toApi() } },
                secondMoves.map { row: List<FfiComparisonSegment> -> row.map { it.toApi() } },
                steps.map { line: List<FfiComparisonSegment> -> line.map { it.toApi() } },
                summary,
                differing,
                lines,
            )
    }

private fun FfiLabelling.toApi(): Labelling =
    when (this) {
        FfiLabelling.ONE_TWO_THREE -> Labelling.ONE_TWO_THREE
        FfiLabelling.ONE_THREE_TWO -> Labelling.ONE_THREE_TWO
        FfiLabelling.TWO_ONE_THREE -> Labelling.TWO_ONE_THREE
        FfiLabelling.TWO_THREE_ONE -> Labelling.TWO_THREE_ONE
        FfiLabelling.THREE_ONE_TWO -> Labelling.THREE_ONE_TWO
        FfiLabelling.THREE_TWO_ONE -> Labelling.THREE_TWO_ONE
    }

private fun Labelling.toFfi(): FfiLabelling =
    when (this) {
        Labelling.ONE_TWO_THREE -> FfiLabelling.ONE_TWO_THREE
        Labelling.ONE_THREE_TWO -> FfiLabelling.ONE_THREE_TWO
        Labelling.TWO_ONE_THREE -> FfiLabelling.TWO_ONE_THREE
        Labelling.TWO_THREE_ONE -> FfiLabelling.TWO_THREE_ONE
        Labelling.THREE_ONE_TWO -> FfiLabelling.THREE_ONE_TWO
        Labelling.THREE_TWO_ONE -> FfiLabelling.THREE_TWO_ONE
    }

private fun FfiMove.toApi(): Move = Move(from, to)

private fun List<FfiMove>.toApiMoves(): List<Move> = map { move: FfiMove -> move.toApi() }

private fun FfiPegState.toApi(): PegState = PegState(number, label, discs)

private fun FfiBoardState.toApi(): BoardState =
    BoardState(
        discCount = discCount,
        labelling = labelling.toApi(),
        pegs = pegs.map { peg: FfiPegState -> peg.toApi() },
        moveCount = moveCount,
        textLines = textLines,
    )

private fun FfiHistoryEntry.toApi(): HistoryEntry = HistoryEntry(number, physicalMove.toApi(), text)

private fun FfiRecipe.toApi(): Recipe = Recipe(name, discCount, moves.toApiMoves(), startPeg, goalPeg)

private fun FfiSaveResult.toApi(): SaveResult = SaveResult(recipe.toApi(), overwrote, message)

private fun FfiRebindingView.toApi(): RebindingView =
    RebindingView(
        leftHeader = leftHeader,
        labelMoves = labelMoves.toApiMoves(),
        bindings = bindings.map { binding: FfiBinding -> Binding(binding.label, binding.peg) },
        reboundMoves = reboundMoves.toApiMoves(),
        textLines = textLines,
    )

private fun FfiWinState.toApi(): WinState =
    when (this) {
        FfiWinState.InProgress -> WinState.InProgress
        is FfiWinState.Won -> WinState.Won(moveCount, optimalMoveCount, firstWinOfSession, celebrationLines)
    }

private fun FfiMoveRejection.toApi(): MoveRejection =
    when (this) {
        FfiMoveRejection.LABEL_OUT_OF_RANGE -> MoveRejection.LABEL_OUT_OF_RANGE
        FfiMoveRejection.SAME_PEG -> MoveRejection.SAME_PEG
        FfiMoveRejection.SOURCE_EMPTY -> MoveRejection.SOURCE_EMPTY
        FfiMoveRejection.LARGER_ON_SMALLER -> MoveRejection.LARGER_ON_SMALLER
    }

private fun FfiMoveResult.toApi(): MoveResult =
    when (this) {
        is FfiMoveResult.Moved -> MoveResult.Moved(physicalMove.toApi(), rebinding?.toApi(), winState.toApi())
        is FfiMoveResult.Rejected -> MoveResult.Rejected(reason.toApi(), message)
    }

private fun FfiApplyResult.toApi(): ApplyResult =
    when (this) {
        is FfiApplyResult.NotFound -> ApplyResult.NotFound(name, lines)
        is FfiApplyResult.Applied ->
            ApplyResult.Applied(
                recipe = recipe.toApi(),
                rebinding = rebinding?.toApi(),
                appliedMoves = appliedMoves.toApiMoves(),
                stoppedMessage = stoppedMessage,
                lines = lines,
                winState = winState.toApi(),
            )
    }

private fun FfiCommandResult.toApi(): CommandResult = CommandResult(lines, teachingLines, quit)
