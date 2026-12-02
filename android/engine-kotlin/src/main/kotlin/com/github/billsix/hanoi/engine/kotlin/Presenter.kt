package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move

// --- Labelling --------------------------------------------------------------

/** The 1-based label on the tower with 0-based index [towerIndex]. */
internal fun Labelling.labelOnTower(towerIndex: Int): Int = labels[towerIndex]

/** The labelling under which pegs 1, 2, 3 wear [labels], or `null` if there is none. */
internal fun labellingFor(labels: List<Int>): Labelling? =
    Labelling.entries.firstOrNull { labelling: Labelling -> labelling.labels == labels }

/** The 0-based tower wearing the 1-based [label], or `null` when [label] is not 1, 2 or 3. */
internal fun Labelling.towerWearing(label: Int): Int? {
    val towerIndex: Int = labels.indexOf(label)
    return if (towerIndex >= 0) towerIndex else null
}

/**
 * Translates a move typed in labels into 0-based towers.
 *
 * @return the tower move, or `null` when either label is not 1, 2 or 3.
 */
internal fun Labelling.labelsToTowers(fromLabel: Int, toLabel: Int): TowerMove? {
    val fromPeg: Int = towerWearing(fromLabel) ?: return null
    val toPeg: Int = towerWearing(toLabel) ?: return null
    return TowerMove(fromPeg, toPeg)
}

// --- Layout maths -----------------------------------------------------------

/** The gap, in characters, between adjacent pegs of the text board. */
internal const val PEG_GAP: Int = 5

/** The character width of a peg column in a game of [discCount] discs. */
internal fun pegVisualWidth(discCount: Int): Int = discCount * 2 - 1

/** The full width of the text board for [discCount] discs. */
internal fun totalWidth(discCount: Int): Int = (pegVisualWidth(discCount) + PEG_GAP) * 3 - PEG_GAP

/** The character width of a disc of [size]. */
internal fun diskCharWidth(size: Int): Int = size * 2 - 1

/** The blanks left of a disc of [size] that centre it in a peg column. */
internal fun paddingLeft(discCount: Int, size: Int): Int =
    (pegVisualWidth(discCount) - diskCharWidth(size)) / 2

/** The 0-based column of the centre of tower [towerIndex]. */
internal fun pegCenterX(discCount: Int, towerIndex: Int): Int =
    towerIndex * (pegVisualWidth(discCount) + PEG_GAP) + pegVisualWidth(discCount) / 2

/** The board width plus the margin a full-screen text interface draws around it. */
internal fun minCols(discCount: Int): Int = totalWidth(discCount) + 4

// --- Text rendering ---------------------------------------------------------

/**
 * Draws [game] as text lines, top first: rows `0..n` hold the pegs with the discs over them,
 * then the base line, then the label row under [labelling], then, when [labelling] is not the
 * default, the physical `1 2 3` reference row. Every line is [totalWidth] characters wide. A
 * game of no discs draws as no lines.
 */
internal fun render(game: HanoiGame, labelling: Labelling): List<String> {
    val discCount: Int = game.discCount
    if (discCount == 0) {
        return emptyList()
    }
    val width: Int = totalWidth(discCount)
    val grid: List<CharArray> = List(discCount + 3) { CharArray(width) { ' ' } }
    val pegWidth: Int = pegVisualWidth(discCount)
    val towers: List<List<Int>> = game.towers
    for (towerIndex: Int in 0..2) {
        val centre: Int = pegCenterX(discCount, towerIndex)
        for (row: Int in 0..discCount) {
            grid[row][centre] = '|'
        }
        // The bottom disc sits on row n; each next disc is one row up.
        towers[towerIndex].forEachIndexed { height: Int, size: Int ->
            val start: Int = centre - pegWidth / 2 + paddingLeft(discCount, size)
            grid[discCount - height].fill('*', start, start + diskCharWidth(size))
        }
        grid[discCount + 2][centre] = labelDigit(labelling.labelOnTower(towerIndex))
    }
    grid[discCount + 1].fill('=')
    val lines: List<String> = grid.map { row: CharArray -> String(row) }
    if (labelling == Labelling.ONE_TWO_THREE) {
        return lines
    }
    val reference: CharArray = CharArray(width) { ' ' }
    for (towerIndex: Int in 0..2) {
        reference[pegCenterX(discCount, towerIndex)] = labelDigit(towerIndex + 1)
    }
    return lines + String(reference)
}

/** The character for a peg number or label 1 to 3. */
private fun labelDigit(label: Int): Char = '0' + label

/** [render] with a trailing `Moves: <count>` line. */
internal fun renderWithLegend(game: HanoiGame, labelling: Labelling): List<String> =
    render(game, labelling) + "Moves: ${game.currentMoves}"

/** The numbered move list, one `<n>. <from> -> <to>` line per move of [moves]. */
internal fun formatMoveTally(moves: List<Move>): List<String> =
    moves.mapIndexed { index: Int, move: Move -> "${index + 1}. ${move.from} -> ${move.to}" }

// --- How to play ------------------------------------------------------------

/** The onboarding text: the goal, the two rules and the method. */
internal const val HOWTO_TEXT: String =
    "Move the whole stack of discs from peg 1 to peg 3.\n" +
        "• Move one disc at a time — always the top disc of a peg.\n" +
        "• Never place a larger disc on a smaller one.\n" +
        "\n" +
        "The method this teaches: solve a SMALL stack, then RELABEL the pegs to\n" +
        "reuse that solution for a bigger stack — \"solve small, relabel, replay.\"\n" +
        "Relabelling and saved recipes unlock after your first win.\n" +
        "\n" +
        "New Game also lets you start the stack on any peg and choose any other\n" +
        "peg as the goal; peg 1 to peg 3 is the default, and the only game whose\n" +
        "solution can be saved as a recipe."

// --- Start and goal pegs (feature-spec §4.1) -------------------------------

/** Shown instead of a save offer, and given by a refused save, outside peg 1 to peg 3. */
internal const val RECIPES_ONLY_ONE_TO_THREE: String =
    "Recipes are saved only from a game from peg 1 to peg 3; start a new game with the " +
        "default pegs to save a solution."

/** The goal line for a game of [discCount] discs from tower [startPeg] to tower [goalPeg]. */
internal fun formatGoal(discCount: Int, startPeg: Int, goalPeg: Int): String {
    val pegs: String = "from peg ${startPeg + 1} to peg ${goalPeg + 1}"
    return if (discCount == 1) "Goal: move the disc $pegs" else "Goal: move all $discCount discs $pegs"
}

/** Why a start/goal choice of peg numbers is refused, or `null` for a valid pair. */
internal fun startGoalError(startLabel: Int, goalLabel: Int): String? =
    when {
        startLabel !in 1..3 || goalLabel !in 1..3 -> "Pegs are numbered 1, 2 and 3."
        startLabel == goalLabel -> "The start and goal pegs must be different pegs."
        else -> null
    }

// --- Win celebration --------------------------------------------------------

/** The name offered when saving a solved game of [discCount] discs: `solve-<discCount>`. */
internal fun defaultRecipeName(discCount: Int): String = "solve-$discCount"

/** The optimal move count for [discCount] discs, `2^discCount - 1`. */
internal fun minMoves(discCount: Int): Int = (1 shl discCount) - 1

/**
 * The message shown on winning: the congratulation, the result against [minMoves], and, when
 * [firstWin], three lines that teach what recipes are.
 */
internal fun formatWinCelebration(
    discCount: Int,
    moves: Int,
    minMoves: Int,
    firstWin: Boolean,
    recipeAllowed: Boolean = true,
): List<String> {
    val noun: String = if (moves == 1) "move" else "moves"
    val result: String =
        if (moves == minMoves) {
            "Optimal — the fewest possible for $discCount discs."
        } else {
            "That is ${moves - minMoves} more than the optimal $minMoves for $discCount discs."
        }
    val teaching: List<String> =
        if (!recipeAllowed) {
            listOf(RECIPES_ONLY_ONE_TO_THREE)
        } else if (firstWin) {
            listOf(
                "You can save this solution as a recipe and replay it on a new game —",
                "even a bigger stack — by relabelling the pegs.",
                "That is the method: \"solve small, relabel, replay\".",
            )
        } else {
            emptyList()
        }
    return listOf("Congratulations — you solved it in $moves $noun!", result) + teaching
}
