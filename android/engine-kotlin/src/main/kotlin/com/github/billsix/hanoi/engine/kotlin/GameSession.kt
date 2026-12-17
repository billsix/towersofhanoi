package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.ComparisonSegment
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe

/**
 * What a dispatched command produced.
 *
 * @property lines the lines to show the player.
 * @property quit whether the command asked to leave the game.
 */
internal data class DispatchResult(val lines: List<String> = emptyList(), val quit: Boolean = false)

/** What became of one attempted move. */
internal sealed interface MoveOutcome {
    /** The move was made between [towers] and recorded. */
    data class Done(val towers: TowerMove) : MoveOutcome

    /** A label is not 1, 2 or 3. */
    data object LabelOutOfRange : MoveOutcome

    /** The source peg holds no disc. */
    data object SourceEmpty : MoveOutcome

    /** Disc [moving] would land on the smaller disc [under]. */
    data class LargerOnSmaller(val moving: Int, val under: Int) : MoveOutcome

    /** Illegal for another reason: the source and the destination are the same peg. */
    data object Invalid : MoveOutcome
}

/**
 * What became of applying a recipe.
 *
 * @property recipe the recipe, or `null` when no recipe has the requested name.
 * @property lines the text log.
 * @property appliedMoves the moves made, in default-label space.
 * @property stoppedMessage why the replay stopped early, or `null`.
 */
internal data class ApplyOutcome(
    val recipe: Recipe?,
    val lines: List<String>,
    val appliedMoves: List<Move>,
    val stoppedMessage: String?,
)

/**
 * One game in progress (board, labelling, move recorder) plus the recipe [registry] that
 * outlives it. [dispatch] turns any parsed [Command] into display lines; every front-end path
 * goes through it or through the typed methods it is built from.
 *
 * @property registry the recipe store shared across the games of a session.
 */
internal class GameSession(
    discCount: Int,
    val registry: RecipeRegistry,
    startPeg: Int = 0,
    goalPeg: Int = 2,
) {
    /** The board. Replaced, not edited, by [truncateTo]. */
    var game: HanoiGame = HanoiGame(discCount, startPeg, goalPeg)
        private set

    /** The labelling the pegs currently wear. */
    var labelling: Labelling = Labelling.ONE_TWO_THREE

    /** The moves of this game, in default-label space. */
    val recorder: Recorder = Recorder()

    /** The number of discs the game started with. */
    val discCount: Int
        get() = game.discCount

    /** How many moves have been made. */
    val currentMoves: Int
        get() = game.currentMoves

    /** Whether the game is solved. */
    fun isWon(): Boolean = game.isWon()

    /** The optimal move count for this game. */
    fun minMoves(): Int = minMoves(discCount)

    /** The board as it was after the first [count] moves; the session is unchanged. */
    fun stateAfter(count: Int): HanoiGame {
        val moves: List<Move> = recorder.defaultMoves
        return replayDefaultMoves(
            discCount,
            moves.take(count.coerceIn(0, moves.size)),
            game.startPeg,
            game.goalPeg,
        )
    }

    /** Drops every move after the first [count], putting the board back to that point. */
    fun truncateTo(count: Int) {
        game = stateAfter(count)
        recorder.truncate(count)
    }

    /** The legal moves in the current labels, sorted by from-label then to-label. */
    fun validMoves(): List<Move> =
        game.moveOptions()
            .map { towers: TowerMove ->
                Move(labelling.labelOnTower(towers.fromPeg), labelling.labelOnTower(towers.toPeg))
            }
            .sortedWith(compareBy({ move: Move -> move.from }, { move: Move -> move.to }))

    /** [validMoves] as `Valid moves: a -> b, ...`, or `No valid moves.` */
    fun validMovesStr(): String {
        val pairs: List<String> = validMoves().map { move: Move -> "${move.from} -> ${move.to}" }
        return if (pairs.isEmpty()) "No valid moves." else "Valid moves: " + pairs.joinToString(", ")
    }

    /**
     * The extra lines a text front-end prints after a plain move: the three-column rebinding
     * table for that one move, when [command] is a move that succeeded ([result] has no
     * lines) under a non-default labelling. Empty otherwise.
     *
     * Kept apart from the move's own lines because a graphical front-end reads any line from a
     * move as a rejection.
     */
    fun moveTeachingLines(command: Command, result: DispatchResult): List<String> =
        if (command is MoveCmd && result.lines.isEmpty()) {
            formatRebindingTable(
                listOf(Move(command.fromLabel, command.toLabel)),
                labelling,
                MOVE_LEFT_HEADER,
            )
        } else {
            emptyList()
        }

    /**
     * Saves the recorded moves as the recipe [name].
     *
     * @return the recipe and whether it replaced one of the same name.
     */
    fun saveRecipe(name: String): Pair<Recipe, Boolean> {
        val overwrote: Boolean = name in registry
        val recipe: Recipe = recorder.toRecipe(name, discCount, game.startPeg + 1, game.goalPeg + 1)
        registry.save(recipe)
        return Pair(recipe, overwrote)
    }

    /** The confirmation line for a save of [name]. */
    fun saveMessage(name: String, overwrote: Boolean): String =
        if (overwrote) {
            "Overwrote recipe ${pythonRepr(name)}."
        } else {
            "Saved recipe ${pythonRepr(name)}."
        }

    /** Runs [command] and returns what to show. */
    fun dispatch(command: Command): DispatchResult =
        when (command) {
            is MoveCmd ->
                DispatchResult(moveLines(command, tryMove(command.fromLabel, command.toLabel)))
            is RelabelCmd -> DispatchResult(handleRelabel(command))
            is ApplyCmd -> DispatchResult(applyRecipe(command.name).lines)
            is ShowCmd -> DispatchResult(handleShow(command))
            is CompareCmd -> DispatchResult(handleCompare(command))
            ListCmd -> DispatchResult(handleList())
            HistoryCmd -> DispatchResult(handleHistory())
            is SaveCmd ->
                DispatchResult(
                    listOf(
                        "Save only works after winning a game. " +
                            "Keep playing — you'll be prompted to name the recipe " +
                            "when you finish.",
                    ),
                )
            HelpCmd -> DispatchResult(HELP_TEXT.lines())
            QuitCmd -> DispatchResult(quit = true)
            EmptyCmd -> DispatchResult()
            is ParseError -> DispatchResult(listOf(command.message))
        }

    /** Attempts the move from [fromLabel] to [toLabel], recording it when it is legal. */
    fun tryMove(fromLabel: Int, toLabel: Int): MoveOutcome {
        val towers: TowerMove =
            labelling.labelsToTowers(fromLabel, toLabel) ?: return MoveOutcome.LabelOutOfRange
        if (game.makeMove(towers)) {
            recorder.record(towers.fromPeg + 1, towers.toPeg + 1)
            return MoveOutcome.Done(towers)
        }
        val moving: Int = game.top(towers.fromPeg) ?: return MoveOutcome.SourceEmpty
        val under: Int? = game.top(towers.toPeg)
        return if (under != null && moving > under) {
            MoveOutcome.LargerOnSmaller(moving, under)
        } else {
            MoveOutcome.Invalid
        }
    }

    /** The lines for [outcome] of [command]: none on success, one sentence otherwise. */
    fun moveLines(command: MoveCmd, outcome: MoveOutcome): List<String> =
        when (outcome) {
            is MoveOutcome.Done -> emptyList()
            MoveOutcome.LabelOutOfRange ->
                listOf("Label out of range: ${command.fromLabel}, ${command.toLabel}.")
            MoveOutcome.SourceEmpty ->
                listOf("Peg ${command.fromLabel} is empty — nothing to move.")
            is MoveOutcome.LargerOnSmaller ->
                listOf(
                    "Can't put disc ${outcome.moving} on disc ${outcome.under} " +
                        "— larger on smaller.",
                )
            MoveOutcome.Invalid -> listOf("Invalid move.")
        }

    /** Sets the labelling from [command]; returns the confirmation or the refusal. */
    private fun handleRelabel(command: RelabelCmd): List<String> {
        val newLabelling: Labelling =
            labellingFor(command.labels)
                ?: return listOf("No labelling matches (${command.labels.joinToString(", ")}).")
        labelling = newLabelling
        return listOf(relabelMessage(newLabelling))
    }

    /** The confirmation line for a relabel to [newLabelling]. */
    fun relabelMessage(newLabelling: Labelling): String =
        "Relabelled: physical pegs 1,2,3 now show as ${newLabelling.labels.joinToString(",")}."

    /**
     * Replays the recipe [name] under the current labelling, recording each move made.
     *
     * The log is a header; then, under a non-default labelling, the three-column rebinding
     * table between blank lines, or, under the default labelling, one `step N: a -> b` line
     * per move; then `Done.`, or a `stopped` line at the first illegal move.
     */
    fun applyRecipe(name: String): ApplyOutcome {
        val recipe: Recipe =
            registry.get(name)
                ?: return ApplyOutcome(null, listOf(noRecipeMessage(name)), emptyList(), null)
        val table: List<String> = formatRebindingTable(recipe.moves, labelling)
        val lines: MutableList<String> =
            mutableListOf("Applying recipe ${pythonRepr(recipe.name)} (${recipe.moves.size} moves):")
        if (table.isNotEmpty()) {
            lines.add("")
            lines.addAll(table)
            lines.add("")
        }
        val applied: MutableList<Move> = mutableListOf()
        var stoppedMessage: String? = null
        applySequence(recipe, game, labelling).forEachIndexed { index: Int, step: StepResult ->
            when (step) {
                is StepResult.Applied -> {
                    // The table already lists every move, so the per-step log is for the
                    // default labelling only.
                    if (table.isEmpty()) {
                        val shown: Move = step.recipeMove
                        lines.add("  step ${index + 1}: ${shown.from} -> ${shown.to}")
                    }
                    recorder.record(step.fromPeg + 1, step.toPeg + 1)
                    applied.add(Move(step.fromPeg + 1, step.toPeg + 1))
                }
                is StepResult.Failed -> {
                    lines.add("  step ${index + 1}: stopped — ${step.error}")
                    stoppedMessage = step.error
                }
            }
        }
        if (stoppedMessage == null) {
            lines.add("Done.")
        }
        return ApplyOutcome(recipe, lines, applied, stoppedMessage)
    }

    /** The line for a recipe name that is not saved. */
    private fun noRecipeMessage(name: String): String =
        "No recipe named ${pythonRepr(name)}. Try 'list' to see saved recipes."

    /** The moves of the recipe [command] names, one line each under a header. */
    private fun handleShow(command: ShowCmd): List<String> {
        val recipe: Recipe =
            registry.get(command.name) ?: return listOf(noRecipeMessage(command.name))
        val plural: String = if (recipe.moves.size == 1) "" else "s"
        val header: String =
            "Recipe ${pythonRepr(recipe.name)} " +
                "(${recipe.discCount} discs, peg ${recipe.startPeg} to peg ${recipe.goalPeg}, " +
                "${recipe.moves.size} move$plural):"
        return listOf(header) +
            recipe.moves.mapIndexed { index: Int, move: Move ->
                "  step ${index + 1}: ${move.from} -> ${move.to}"
            }
    }

    /**
     * Splits the words after `compare` into two saved recipe names. A name may hold spaces, so
     * every split at a space is tried; the first whose halves both name saved recipes wins.
     */
    fun splitCompareNames(names: String): Pair<String, String>? {
        val words: List<String> = names.words()
        return (1 until words.size)
            .map { i: Int ->
                Pair(words.take(i).joinToString(" "), words.drop(i).joinToString(" "))
            }
            .firstOrNull { (first: String, second: String) ->
                first in registry && second in registry
            }
    }

    /** Two recipes side by side, or why they cannot be. */
    private fun handleCompare(command: CompareCmd): List<String> {
        val pair: Pair<String, String> =
            splitCompareNames(command.names)
                ?: return listOf(
                    "No two saved recipes are named in ${pythonRepr(command.names)}. " +
                        "Try 'list' to see saved recipes.",
                )
        return compareRecipes(pair.first, pair.second).lines
    }

    /** The recipes [first] and [second] side by side (feature-spec §4.12). */
    fun compareRecipes(first: String, second: String): CompareResult {
        val a: Recipe =
            registry.get(first)
                ?: return CompareResult.NotFound(first, listOf(noRecipeMessage(first)))
        val b: Recipe =
            registry.get(second)
                ?: return CompareResult.NotFound(second, listOf(noRecipeMessage(second)))
        val comparison: Comparison =
            compare(a, b) ?: return CompareResult.Refused(listOf(COMPARE_SAME_DISC_COUNT))
        return CompareResult.Compared(
            comparison.renaming,
            comparisonHeading(comparison),
            renamingRows(comparison),
            bindingRows(comparison),
            rebindingRows(comparison),
            comparisonListSegments(comparison, second = false).map { cell: List<ComparisonSegment> ->
                cell.filter { segment: ComparisonSegment -> segment.text != "  *" }
            },
            comparisonListSegments(comparison, second = true),
            (1..comparison.rows.size).map { step: Int -> renamedStepSegments(comparison, step) },
            comparisonSummary(comparison),
            comparison.differing(),
            formatComparison(comparison),
        )
    }

    /** One summary line per saved recipe, names padded to a common width. */
    private fun handleList(): List<String> {
        val names: List<String> = registry.names()
        if (names.isEmpty()) {
            return listOf("No recipes saved yet.")
        }
        val width: Int = names.maxOf { name: String -> name.codePointLength() }
        return listOf("Saved recipes:") +
            names.mapNotNull(registry::get).map { recipe: Recipe ->
                "  ${recipe.name.leftJustified(width)}  " +
                    "(${recipe.discCount} discs, peg ${recipe.startPeg} to peg ${recipe.goalPeg}, " +
                    "${recipe.moves.size} moves)"
            }
    }

    /**
     * The running move history: a header with the count against the optimum, then the numbered
     * default-space tally, or a placeholder line when no move has been made.
     */
    private fun handleHistory(): List<String> {
        val moves: List<Move> = recorder.defaultMoves
        val noun: String = if (moves.size == 1) "move" else "moves"
        val header: String =
            "History — ${moves.size} $noun (optimal ${minMoves()}, default 1-2-3 labels):"
        return listOf(header) + formatMoveTally(moves).ifEmpty { listOf("  (no moves yet)") }
    }
}
