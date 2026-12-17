package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.ComparisonSegment
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe

// Compare two recipes (feature-spec §4.12), ported from the Python `recipe.compare`. Two solves
// of the same tower from different pegs are one recipe with the pegs renamed. The renaming
// follows from the start and goal pegs alone: start to start, goal to goal, the third peg to the
// third peg.

/**
 * One step of a [Comparison]; each move is `null` past its recipe's end.
 *
 * @property step the 1-indexed step number.
 * @property first the first recipe's move.
 * @property renamed [first] with both pegs renamed.
 * @property second the second recipe's move.
 * @property matches whether [renamed] and [second] are the same move.
 */
internal data class ComparisonRow(
    val step: Int,
    val first: Move?,
    val renamed: Move?,
    val second: Move?,
    val matches: Boolean,
)

/**
 * Two recipes of one disc count, side by side under a peg renaming.
 *
 * @property renaming `renaming[p - 1]` is the peg that peg `p` of [first] becomes.
 * @property rows one row per step of the longer recipe.
 */
internal data class Comparison(
    val first: Recipe,
    val second: Recipe,
    val renaming: List<Int>,
    val rows: List<ComparisonRow>,
) {
    /**
     * The colour label (1, 2 or 3) of [peg]: its role's colour. A peg's role in its recipe is I
     * (initial, the start peg), T (temporary, the third peg) or G (goal), coloured 1, 2 and 3 in
     * every comparison; [renamed] says the peg is named in the second recipe. The renaming maps
     * each role of the first recipe to the same role of the second, so a peg and its image share
     * a colour.
     */
    fun colourOf(peg: Int, renamed: Boolean): Int =
        rolePegs(if (renamed) second else first).indexOf(peg) + 1

    /** The number of rows whose moves do not match. */
    fun differing(): Int = rows.count { row: ComparisonRow -> !row.matches }
}

/** The roles of the three pegs in a recipe, in colour order: I (initial), T (temporary), G (goal). */
internal val ROLES: List<String> = listOf("I", "T", "G")

/** What the role letters stand for. */
internal const val ROLE_LEGEND: String = "I = initial, T = temporary, G = goal"

/** The heading over [rebindingRows]: the renaming read in the variables. */
internal const val REBINDING_HEADING: String = "Rebinding (in the first recipe's letters)"

/** The pegs bound to the roles I, T and G by [recipe]: its start, third and goal pegs. */
internal fun rolePegs(recipe: Recipe): List<Int> =
    listOf(recipe.startPeg, 6 - recipe.startPeg - recipe.goalPeg, recipe.goalPeg)

/** The renaming that turns the first recipe's start and goal pegs into the second's. */
internal fun pegRenaming(
    firstStart: Int,
    firstGoal: Int,
    secondStart: Int,
    secondGoal: Int,
): List<Int> {
    val renaming: MutableList<Int> = mutableListOf(0, 0, 0)
    renaming[firstStart - 1] = secondStart
    renaming[firstGoal - 1] = secondGoal
    renaming[6 - firstStart - firstGoal - 1] = 6 - secondStart - secondGoal
    return renaming
}

/** The refusal of [compare] for two recipes of different disc counts. */
internal const val COMPARE_SAME_DISC_COUNT: String =
    "Only recipes of the same disc count can be compared."

/** Sets two recipes side by side, or `null` when their disc counts differ. */
internal fun compare(first: Recipe, second: Recipe): Comparison? {
    if (first.discCount != second.discCount) {
        return null
    }
    val renaming: List<Int> =
        pegRenaming(first.startPeg, first.goalPeg, second.startPeg, second.goalPeg)
    val steps: Int = maxOf(first.moves.size, second.moves.size)
    val rows: List<ComparisonRow> =
        (0 until steps).map { i: Int ->
            val a: Move? = first.moves.getOrNull(i)
            val renamed: Move? =
                a?.let { move: Move -> Move(renaming[move.from - 1], renaming[move.to - 1]) }
            val b: Move? = second.moves.getOrNull(i)
            ComparisonRow(i + 1, a, renamed, b, renamed != null && renamed == b)
        }
    return Comparison(first, second, renaming, rows)
}

/** The line naming both recipes, their pegs and the disc count. */
internal fun comparisonHeading(comparison: Comparison): String {
    val first: Recipe = comparison.first
    val second: Recipe = comparison.second
    return "Comparing '${first.name}' (peg ${first.startPeg} to peg ${first.goalPeg}) " +
        "with '${second.name}' (peg ${second.startPeg} to peg ${second.goalPeg}), " +
        "${first.discCount} discs:"
}

/**
 * The renaming as a table: one row per peg `p` of the first recipe, `peg p` beside the peg it
 * becomes in the second, both in the colour of `p`'s role.
 */
internal fun renamingRows(comparison: Comparison): List<List<ComparisonSegment>> =
    (1..3).map { peg: Int ->
        listOf(
            ComparisonSegment("peg $peg", comparison.colourOf(peg, renamed = false)),
            ComparisonSegment("peg ${comparison.renaming[peg - 1]}", comparison.colourOf(peg, renamed = false)),
        )
    }

/**
 * The roles as variables: one row per role, `I = <peg>` for the first recipe beside the same
 * for the second, both in the role's colour, so a reader sees the colours as the variables I, T
 * and G, bound to different pegs by each recipe.
 */
internal fun bindingRows(comparison: Comparison): List<List<ComparisonSegment>> {
    val firsts: List<Int> = rolePegs(comparison.first)
    val seconds: List<Int> = rolePegs(comparison.second)
    return ROLES.mapIndexed { k: Int, role: String ->
        listOf(
            ComparisonSegment("$role = ${firsts[k]}", k + 1),
            ComparisonSegment("$role = ${seconds[k]}", k + 1),
        )
    }
}

/**
 * The renaming read in the first recipe's variables, one row per role: the role (I, T or G) of
 * one of the first recipe's pegs, and the role in the first recipe of the peg it becomes.
 * `I -> I, T -> G, G -> T` says the second recipe is the first with its T and G pegs swapped.
 * Each letter is drawn in its own role's colour.
 */
internal fun rebindingRows(comparison: Comparison): List<List<ComparisonSegment>> {
    val firsts: List<Int> = rolePegs(comparison.first)
    return ROLES.mapIndexed { k: Int, role: String ->
        val j: Int = firsts.indexOf(comparison.renaming[firsts[k] - 1])
        listOf(ComparisonSegment(role, k + 1), ComparisonSegment(ROLES[j], j + 1))
    }
}

/**
 * One recipe's moves as coloured list rows, one per step of the comparison:
 * `<step>: <from> -> <to>` with each peg number its own segment, coloured by
 * [Comparison.colourOf] (the second recipe's pegs in the colour of the first-recipe peg that
 * renames to them), ending in a plain `  *` when the step's moves differ under the renaming,
 * and empty past the end of a shorter recipe, so the two lists line up step for step. [second]
 * picks the second recipe.
 */
internal fun comparisonListSegments(comparison: Comparison, second: Boolean): List<List<ComparisonSegment>> =
    comparison.rows.map { row: ComparisonRow ->
        val move: Move? = if (second) row.second else row.first
        val cell: List<ComparisonSegment> =
            move?.let {
                listOf(
                    ComparisonSegment("${row.step}: ", 0),
                    ComparisonSegment("${it.from}", comparison.colourOf(it.from, second)),
                    ComparisonSegment(" -> ", 0),
                    ComparisonSegment("${it.to}", comparison.colourOf(it.to, second)),
                )
            } ?: emptyList()
        if (row.matches) cell else cell + ComparisonSegment("  *", 0)
    }

/** One recipe's moves as plain list rows: [comparisonListSegments], each row's texts joined. */
internal fun comparisonList(comparison: Comparison, second: Boolean): List<String> =
    comparisonListSegments(comparison, second).map { row: List<ComparisonSegment> ->
        row.joinToString("") { segment: ComparisonSegment -> segment.text }
    }

/**
 * One step (1-indexed) of the first recipe renamed, beside the second's move, each peg number
 * its own segment coloured by [Comparison.colourOf].
 */
internal fun renamedStepSegments(comparison: Comparison, step: Int): List<ComparisonSegment> {
    val row: ComparisonRow = comparison.rows[step - 1]
    val first: String = comparison.first.name
    val second: String = comparison.second.name

    fun moveSegments(move: Move, renamed: Boolean): List<ComparisonSegment> =
        listOf(
            ComparisonSegment("${move.from}", comparison.colourOf(move.from, renamed)),
            ComparisonSegment(" -> ", 0),
            ComparisonSegment("${move.to}", comparison.colourOf(move.to, renamed)),
        )

    val line: MutableList<ComparisonSegment> = mutableListOf()
    val firstMove: Move? = row.first
    val renamedMove: Move? = row.renamed
    if (firstMove != null && renamedMove != null) {
        line.add(ComparisonSegment("Step $step: '$first' ", 0))
        line.addAll(moveSegments(firstMove, false))
        line.add(ComparisonSegment(", renamed ", 0))
        line.addAll(moveSegments(renamedMove, true))
    } else {
        line.add(ComparisonSegment("Step $step: '$first' has no move", 0))
    }
    val secondMove: Move? = row.second
    if (secondMove != null) {
        line.add(ComparisonSegment("; '$second' ", 0))
        line.addAll(moveSegments(secondMove, true))
    } else {
        line.add(ComparisonSegment("; '$second' has no move", 0))
    }
    line.add(ComparisonSegment(if (row.matches) "." else " (differs).", 0))
    return line
}

/** The line counting the steps that differ. */
internal fun comparisonSummary(comparison: Comparison): String {
    val differing: Int = comparison.differing()
    val verb: String = if (differing == 1) "differs" else "differ"
    return if (differing == 0) {
        "Every move matches under the renaming."
    } else {
        "$differing of ${comparison.rows.size} steps $verb (marked *)."
    }
}

/**
 * The comparison as plain text lines, for a front-end without lists: the heading, the renaming
 * table, the two recipes' moves in two columns, and the summary. Trailing spaces are trimmed.
 */
internal fun formatComparison(comparison: Comparison): List<String> {
    val names: List<String> = listOf(comparison.first.name, comparison.second.name)

    fun columns(left: List<String>, right: List<String>, indent: String): List<String> {
        fun widthOf(text: String): Int = text.removeSuffix("  *").codePointLength()
        val widths: List<Int> =
            listOf(left, right).mapIndexed { column: Int, cells: List<String> ->
                maxOf(widthOf(names[column]), cells.maxOfOrNull { cell: String -> widthOf(cell) } ?: 0)
            }
        val rows: List<String> =
            listOf(
                "$indent${names[0].leftJustified(widths[0])}   ${names[1]}",
                "$indent${"-".repeat(widths[0])}   ${"-".repeat(widths[1])}",
            ) +
                left.zip(right).map { (a: String, b: String) ->
                    "$indent${a.leftJustified(widths[0])}   $b"
                }
        return rows.map { row: String -> row.trimEnd() }
    }

    val renaming: List<List<ComparisonSegment>> = renamingRows(comparison)
    return listOf(comparisonHeading(comparison), "  Renaming:") +
        columns(
            renaming.map { row: List<ComparisonSegment> -> row[0].text },
            renaming.map { row: List<ComparisonSegment> -> row[1].text },
            "    ",
        ) +
        listOf("  Variables ($ROLE_LEGEND):") +
        columns(
            bindingRows(comparison).map { row: List<ComparisonSegment> -> row[0].text },
            bindingRows(comparison).map { row: List<ComparisonSegment> -> row[1].text },
            "    ",
        ) +
        listOf("  $REBINDING_HEADING:") +
        rebindingRows(comparison).map { row: List<ComparisonSegment> ->
            "    ${row[0].text} -> ${row[1].text}"
        } +
        columns(
            comparisonList(comparison, second = false).map { cell: String -> cell.removeSuffix("  *") },
            comparisonList(comparison, second = true),
            "  ",
        ) +
        listOf("  ${comparisonSummary(comparison)}")
}
