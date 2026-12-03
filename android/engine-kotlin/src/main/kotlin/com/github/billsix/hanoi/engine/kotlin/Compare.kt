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
     * The colour label (1, 2 or 3) of [peg]: its own number in the first column, and in the
     * renamed or second column the first-recipe peg that renames to it, so a peg and its image
     * share a colour.
     */
    fun colourOf(peg: Int, renamed: Boolean): Int =
        if (renamed) renaming.indexOf(peg) + 1 else peg

    /** The number of rows whose moves do not match. */
    fun differing(): Int = rows.count { row: ComparisonRow -> !row.matches }
}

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

/**
 * The comparison as lines of coloured segments: a heading, the renaming, the column headings,
 * one line per step (a differing one ends in `  *`), and a summary.
 */
internal fun comparisonSegments(comparison: Comparison): List<List<ComparisonSegment>> {
    fun plain(text: String): ComparisonSegment = ComparisonSegment(text, 0)

    fun moveCell(move: Move?, step: Int, renamed: Boolean): List<ComparisonSegment> =
        if (move == null) {
            emptyList()
        } else {
            listOf(
                plain("$step: "),
                ComparisonSegment("${move.from}", comparison.colourOf(move.from, renamed)),
                plain(" -> "),
                ComparisonSegment("${move.to}", comparison.colourOf(move.to, renamed)),
            )
        }

    fun widthOf(cell: List<ComparisonSegment>): Int =
        cell.sumOf { segment: ComparisonSegment -> segment.text.codePointLength() }

    val first: Recipe = comparison.first
    val second: Recipe = comparison.second
    val headers: List<String> = listOf(first.name, "Renamed", second.name)
    val cells: List<List<List<ComparisonSegment>>> =
        comparison.rows.map { row: ComparisonRow ->
            listOf(
                moveCell(row.first, row.step, false),
                moveCell(row.renamed, row.step, true),
                moveCell(row.second, row.step, true),
            )
        }
    val widths: List<Int> =
        (0..2).map { column: Int ->
            maxOf(
                headers[column].codePointLength(),
                cells.maxOfOrNull { cell: List<List<ComparisonSegment>> ->
                    widthOf(cell[column])
                } ?: 0,
            )
        }
    val renamingLine: MutableList<ComparisonSegment> = mutableListOf(plain("  Renaming: "))
    for (peg: Int in 1..3) {
        if (peg > 1) {
            renamingLine.add(plain(", "))
        }
        renamingLine.add(plain("peg "))
        renamingLine.add(ComparisonSegment("$peg", peg))
        renamingLine.add(plain(" -> peg "))
        renamingLine.add(ComparisonSegment("${comparison.renaming[peg - 1]}", peg))
    }
    val headerText: String =
        headers.indices.joinToString("   ") { column: Int ->
            headers[column].leftJustified(widths[column])
        }
    val lines: MutableList<List<ComparisonSegment>> =
        mutableListOf(
            listOf(
                plain(
                    "Comparing '${first.name}' (peg ${first.startPeg} to peg ${first.goalPeg}) " +
                        "with '${second.name}' (peg ${second.startPeg} to peg ${second.goalPeg}), " +
                        "${first.discCount} discs:",
                ),
            ),
            renamingLine,
            listOf(plain("  ${headerText.trimEnd()}")),
            listOf(plain("  " + widths.joinToString("   ") { width: Int -> "-".repeat(width) })),
        )
    comparison.rows.zip(cells).forEach { (row: ComparisonRow, cell: List<List<ComparisonSegment>>) ->
        val line: MutableList<ComparisonSegment> = mutableListOf(plain("  "))
        cell.forEachIndexed { column: Int, segments: List<ComparisonSegment> ->
            if (column > 0) {
                line.add(plain("   "))
            }
            line.addAll(segments)
            line.add(plain(" ".repeat(widths[column] - widthOf(segments))))
        }
        if (!row.matches) {
            line.add(plain("  *"))
        }
        lines.add(line)
    }
    val differing: Int = comparison.differing()
    val verb: String = if (differing == 1) "differs" else "differ"
    lines.add(
        listOf(
            plain(
                if (differing == 0) {
                    "  Every move matches under the renaming."
                } else {
                    "  $differing of ${comparison.rows.size} steps $verb (marked *)."
                },
            ),
        ),
    )
    return lines
}

/** The comparison as plain text lines (trailing spaces trimmed): [comparisonSegments], joined. */
internal fun formatComparison(comparison: Comparison): List<String> =
    comparisonSegments(comparison).map { line: List<ComparisonSegment> ->
        line.joinToString("") { segment: ComparisonSegment -> segment.text }.trimEnd()
    }
