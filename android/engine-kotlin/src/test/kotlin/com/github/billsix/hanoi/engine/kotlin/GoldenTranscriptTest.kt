package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.CommandResult
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.engine.WinState
import java.io.File
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Replays the golden transcripts in `android/engine-kotlin/src/test/resources/golden/` through
 * [HanoiEngine] and compares every output line with what the Python engine produced.
 *
 * The transcripts and their file format come from
 * `android/tools/generate_golden_transcripts.py`; its docstring says how to regenerate them.
 */
class GoldenTranscriptTest {
    /**
     * One step of a transcript.
     *
     * @property lineNumber where the step starts in its file, for failure messages.
     * @property input the directive (`!new 3`) or the text command, without the `>|...|` frame.
     * @property isDirective whether [input] is a directive rather than a text command.
     * @property expected the output lines the Python engine gave.
     */
    private data class Step(
        val lineNumber: Int,
        val input: String,
        val isDirective: Boolean,
        val expected: List<String>,
    )

    /** The text between the bars of a `>|text|` or `=|text|` record. */
    private fun framed(record: String): String {
        check(record.length >= 3 && record[1] == '|' && record.endsWith("|")) {
            "not a framed record: $record"
        }
        return record.substring(2, record.length - 1)
    }

    private fun parseTranscript(file: File): List<Step> {
        val steps: MutableList<Step> = mutableListOf()
        file.readLines().forEachIndexed { index: Int, record: String ->
            when (record.firstOrNull()) {
                '#' -> Unit
                '!' -> steps.add(Step(index + 1, record, isDirective = true, expected = emptyList()))
                '>' ->
                    steps.add(Step(index + 1, framed(record), isDirective = false, expected = emptyList()))
                '=' -> {
                    val step: Step = steps.removeLast()
                    steps.add(step.copy(expected = step.expected + framed(record)))
                }
                else -> fail("${file.name}:${index + 1}: unknown record: $record")
            }
        }
        return steps
    }

    /** The state block the generator writes after a step that can change the game. */
    private fun stateLines(engine: HanoiEngine): List<String> {
        val win: List<String> =
            when (val state: WinState = engine.winState) {
                WinState.InProgress -> listOf("[in progress]")
                is WinState.Won -> listOf("[won]") + state.celebrationLines
            }
        return listOf("[board]") +
            engine.board.textLines +
            "Moves: ${engine.moveCount}" +
            engine.validMovesText +
            "[history]" +
            engine.history.map { entry: HistoryEntry -> entry.text } +
            win
    }

    private fun recipeLine(recipe: Recipe): String {
        val moves: String = recipe.moves.joinToString(",") { move: Move -> "${move.from}>${move.to}" }
        return "${recipe.name} discs=${recipe.discCount} moves=$moves"
    }

    /**
     * Runs [step] on the engine in [engines] (creating it at the first `!new`) and returns the
     * output in the generator's layout.
     */
    private fun run(step: Step, engines: MutableList<HanoiEngine>): List<String> {
        if (!step.isDirective) {
            val engine: HanoiEngine = engines.single()
            val result: CommandResult = engine.runCommand(step.input)
            val quit: List<String> = if (result.quit) listOf("[quit]") else emptyList()
            return result.lines + result.teachingLines + quit + stateLines(engine)
        }
        val verb: String = step.input.substringBefore(' ')
        val argument: String = step.input.substringAfter(' ')
        if (verb == "!new") {
            val existing: HanoiEngine? = engines.singleOrNull()
            if (existing == null) {
                engines.add(KotlinHanoiEngine(discCount = argument.toInt()))
            } else {
                existing.newGame(argument.toInt())
            }
            return stateLines(engines.single())
        }
        val engine: HanoiEngine = engines.single()
        return when (verb) {
            "!save" ->
                listOf(engine.saveRecipe(argument).message, "[recipes]") +
                    engine.recipes.map(::recipeLine)
            "!truncate" -> {
                engine.truncateTo(argument.toInt())
                stateLines(engine)
            }
            "!board-after" -> engine.boardAfter(argument.toInt()).textLines
            else -> fail("unknown directive: ${step.input}")
        }
    }

    @Test
    fun everyTranscriptReplaysExactly() {
        val directory: URL =
            checkNotNull(javaClass.getResource("/golden")) { "no golden resources on the test classpath" }
        val files: List<File> =
            File(directory.toURI())
                .listFiles { file: File -> file.name.endsWith(".transcript") }
                .orEmpty()
                .sortedBy { file: File -> file.name }
        assertEquals(EXPECTED_TRANSCRIPTS, files.map { file: File -> file.name.removeSuffix(".transcript") })
        for (file: File in files) {
            val steps: List<Step> = parseTranscript(file)
            assertTrue(steps.isNotEmpty(), "${file.name} has no steps")
            val engines: MutableList<HanoiEngine> = mutableListOf()
            for (step: Step in steps) {
                assertEquals(
                    step.expected.joinToString("\n"),
                    run(step, engines).joinToString("\n"),
                    "${file.name}:${step.lineNumber}: after '${step.input}'",
                )
            }
        }
    }

    private companion object {
        /** The scenarios of the generator, so a missing or stray file fails the test. */
        val EXPECTED_TRANSCRIPTS: List<String> =
            listOf(
                "apply-stops",
                "captured-under-a-relabelling",
                "history-review-and-truncate",
                "illegal-moves",
                "recipe-record-and-apply",
                "relabelling",
                "solve-3-optimal",
            )
    }
}
