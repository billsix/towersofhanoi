package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.RebindingView
import com.github.billsix.hanoi.engine.Recipe
import java.util.TreeMap

// Recipes hold their moves in default-label space: 1-based physical peg numbers, the labels
// that would have shown under ONE_TWO_THREE. A recipe is therefore the same whatever
// labelling was active while it was played. When a recipe is applied, its numbers are read as
// labels under the labelling current at that time, so "1 -> 3" goes to whichever pegs wear 1
// and 3 now: the relabel-and-replay step the program teaches.

/**
 * The log of the moves of one game, in default-label space. The session records each legal
 * move here, typed or applied.
 */
internal class Recorder {
    private val recorded: MutableList<Move> = mutableListOf()

    /** A copy of the moves recorded so far, in order. */
    val defaultMoves: List<Move>
        get() = recorded.toList()

    /** Records a move between physical pegs [fromDefault] and [toDefault], numbered from 1. */
    fun record(fromDefault: Int, toDefault: Int) {
        recorded.add(Move(fromDefault, toDefault))
    }

    /** Discards every recorded move. */
    fun reset() {
        recorded.clear()
    }

    /** Keeps only the first [count] recorded moves. */
    fun truncate(count: Int) {
        recorded.subList(count.coerceIn(0, recorded.size), recorded.size).clear()
    }

    /**
     * The moves recorded so far as a recipe named [name] for [discCount] discs, from peg
     * [startPeg] to peg [goalPeg] (both 1 to 3).
     */
    fun toRecipe(name: String, discCount: Int, startPeg: Int = 1, goalPeg: Int = 3): Recipe =
        Recipe(name, discCount, defaultMoves, startPeg, goalPeg)
}

/**
 * Replays [moves] (default-label space) on a fresh game of [discCount] discs from tower
 * [startPeg] to tower [goalPeg].
 *
 * @return the game after every move.
 * @throws IllegalArgumentException if a move is not legal at its point in the replay.
 */
internal fun replayDefaultMoves(
    discCount: Int,
    moves: List<Move>,
    startPeg: Int = 0,
    goalPeg: Int = 2,
): HanoiGame {
    val game: HanoiGame = HanoiGame(discCount, startPeg, goalPeg)
    for (move: Move in moves) {
        require(game.makeMove(TowerMove(move.from - 1, move.to - 1))) {
            "illegal move ${move.from} -> ${move.to} in replay"
        }
    }
    return game
}

/** The recipes saved in one session, by name. */
internal class RecipeRegistry {
    private val byName: TreeMap<String, Recipe> = TreeMap()

    /** The number of saved recipes. */
    val size: Int
        get() = byName.size

    /** Stores [recipe], replacing a recipe of the same name. */
    fun save(recipe: Recipe) {
        byName[recipe.name] = recipe
    }

    /** The recipe named [name], or `null`. */
    fun get(name: String): Recipe? = byName[name]

    /** The saved names, sorted. */
    fun names(): List<String> = byName.keys.toList()

    /** Whether a recipe named [name] is saved. */
    operator fun contains(name: String): Boolean = byName.containsKey(name)
}

/** The outcome of one recipe move during [applySequence]. */
internal sealed interface StepResult {
    /** The recipe's stored move, read as labels. */
    val recipeMove: Move

    /**
     * The move was made between towers [fromPeg] and [toPeg] (0-based).
     */
    data class Applied(override val recipeMove: Move, val fromPeg: Int, val toPeg: Int) :
        StepResult

    /**
     * The move could not be made; [error] says why. [towers] is where the labels pointed, or
     * `null` when a label does not exist under the labelling.
     */
    data class Failed(override val recipeMove: Move, val towers: TowerMove?, val error: String) :
        StepResult
}

/** Why the recipe move [recipeMove], aimed at [towers], is illegal in [game]. */
private fun explainIllegal(game: HanoiGame, towers: TowerMove, recipeMove: Move): String {
    val step: String = "recipe move '${recipeMove.from} -> ${recipeMove.to}'"
    val moving: Int =
        game.top(towers.fromPeg)
            ?: return "$step: peg ${recipeMove.from} (physical ${towers.fromPeg + 1}) is empty."
    val under: Int? = game.top(towers.toPeg)
    return if (under != null && moving > under) {
        "$step: would put disc $moving on disc $under — larger on smaller."
    } else {
        "$step: illegal in current state."
    }
}

/**
 * Replays [recipe] on [game], reading each stored move as labels under [labelling]. Lazy: each
 * move is made when its result is asked for, and the sequence ends after the first failure.
 *
 * The recipe's disc count is not checked: a recipe from a small game is meant to be applied to
 * a larger one, and move legality is the only gate.
 */
internal fun applySequence(
    recipe: Recipe,
    game: HanoiGame,
    labelling: Labelling,
): Sequence<StepResult> =
    sequence {
        for (recipeMove: Move in recipe.moves) {
            val towers: TowerMove? = labelling.labelsToTowers(recipeMove.from, recipeMove.to)
            val result: StepResult =
                when {
                    towers == null ->
                        StepResult.Failed(
                            recipeMove,
                            null,
                            "Recipe move '${recipeMove.from} -> ${recipeMove.to}' uses a " +
                                "label that doesn't exist under the current labelling.",
                        )
                    game.makeMove(towers) ->
                        StepResult.Applied(recipeMove, towers.fromPeg, towers.toPeg)
                    else ->
                        StepResult.Failed(
                            recipeMove,
                            towers,
                            explainIllegal(game, towers, recipeMove),
                        )
                }
            yield(result)
            if (result is StepResult.Failed) {
                break
            }
        }
    }

/** [applySequence] run to its end. */
internal fun apply(recipe: Recipe, game: HanoiGame, labelling: Labelling): List<StepResult> =
    applySequence(recipe, game, labelling).toList()

// --- The rebinding: a recipe's labels -> physical pegs ----------------------

/** For each label 1, 2, 3, the physical peg (numbered from 1) wearing it under [labelling]. */
internal fun rebinding(labelling: Labelling): List<Binding> =
    (1..3).map { label: Int -> Binding(label, labelling.labels.indexOf(label) + 1) }

/**
 * The rebinding as three explanatory lines for a text interface; empty under the default
 * labelling.
 */
internal fun formatRebinding(labelling: Labelling): List<String> {
    if (labelling == Labelling.ONE_TWO_THREE) {
        return emptyList()
    }
    val body: String =
        rebinding(labelling).joinToString(",  ") { binding: Binding ->
            "label ${binding.label} -> peg ${binding.peg}"
        }
    return listOf(
        "  Rebinding (this recipe's labels -> physical pegs, because you relabelled):",
        "    $body",
        "    Each move below is the recorded label, rebound to the peg after '->'.",
    )
}

/**
 * [moves], given in labels (each 1 to 3), rewritten onto the physical pegs those labels sit on
 * under [labelling].
 */
internal fun reboundMoves(moves: List<Move>, labelling: Labelling): List<Move> =
    moves.map { move: Move ->
        Move(labelling.labels.indexOf(move.from) + 1, labelling.labels.indexOf(move.to) + 1)
    }

/** The heading of the left column when the table shows a recipe. */
internal const val RECIPE_LEFT_HEADER: String = "Recipe (its labels)"

/** The heading of the left column when the table shows one typed move. */
internal const val MOVE_LEFT_HEADER: String = "Move (your labels)"

/**
 * Three aligned text columns: [leftHeader] with one numbered row per move of [moves], the
 * `Rebinding` key of three `label -> peg` rows, and `Rebound (pegs)` with the moves on the
 * physical pegs. Empty under the default labelling.
 */
internal fun formatRebindingTable(
    moves: List<Move>,
    labelling: Labelling,
    leftHeader: String = RECIPE_LEFT_HEADER,
): List<String> {
    if (labelling == Labelling.ONE_TWO_THREE) {
        return emptyList()
    }

    fun numbered(rows: List<Move>): List<String> =
        rows.mapIndexed { index: Int, move: Move -> "${index + 1}: ${move.from} -> ${move.to}" }

    val left: List<String> = numbered(moves)
    val middle: List<String> =
        rebinding(labelling).map { binding: Binding ->
            "label ${binding.label} -> peg ${binding.peg}"
        }
    val right: List<String> = numbered(reboundMoves(moves, labelling))
    val middleHeader: String = "Rebinding"
    val rightHeader: String = "Rebound (pegs)"
    val leftWidth: Int = (left + leftHeader).maxOf { cell: String -> cell.codePointLength() }
    val middleWidth: Int = (middle + middleHeader).maxOf { cell: String -> cell.length }
    val header: List<String> =
        listOf(
            "  ${leftHeader.leftJustified(leftWidth)}   " +
                "${middleHeader.leftJustified(middleWidth)}   $rightHeader",
            "  ${"-".repeat(leftWidth)}   ${"-".repeat(middleWidth)}   " +
                "-".repeat(rightHeader.length),
        )
    val rows: List<String> =
        (0 until maxOf(left.size, middle.size)).map { row: Int ->
            "  ${left.getOrElse(row) { "" }.leftJustified(leftWidth)}   " +
                "${middle.getOrElse(row) { "" }.leftJustified(middleWidth)}   " +
                right.getOrElse(row) { "" }
        }
    return header + rows
}

/**
 * The three-panel view of [moves] (in labels) under [labelling] as data plus its text table,
 * or `null` under the default labelling, which has no rebinding to show.
 */
internal fun rebindingView(
    moves: List<Move>,
    labelling: Labelling,
    leftHeader: String,
): RebindingView? =
    if (labelling == Labelling.ONE_TWO_THREE) {
        null
    } else {
        RebindingView(
            leftHeader = leftHeader,
            labelMoves = moves,
            bindings = rebinding(labelling),
            reboundMoves = reboundMoves(moves, labelling),
            textLines = formatRebindingTable(moves, labelling, leftHeader),
        )
    }
