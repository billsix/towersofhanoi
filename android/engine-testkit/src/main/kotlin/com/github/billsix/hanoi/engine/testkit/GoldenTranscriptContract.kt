package com.github.billsix.hanoi.engine.testkit

import com.github.billsix.hanoi.engine.CommandResult
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.HistoryEntry
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe
import com.github.billsix.hanoi.engine.WinState
import java.net.JarURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.jar.JarEntry
import java.util.stream.Stream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Replays the golden transcripts in `android/engine-testkit/src/main/resources/golden/` through
 * [HanoiEngine] and compares every output line with what the Python engine produced.
 *
 * The transcripts and their file format come from
 * `android/tools/generate_golden_transcripts.py`; its docstring says how to regenerate them.
 *
 * Abstract: the test class of each engine module extends it and supplies [createEngine], so
 * every engine replays the same files.
 */
abstract class GoldenTranscriptContract {
    /** A new engine of the implementation under test, with a fresh game of [discCount] discs. */
    protected abstract fun createEngine(discCount: Int): HanoiEngine

    /**
     * One output line on which an engine is known to differ from the Python oracle.
     *
     * @property oracleLine the line the transcript expects.
     * @property engineLine the line the engine under test gives in its place.
     */
    protected data class Divergence(val oracleLine: String, val engineLine: String)

    /**
     * The steps at which the engine under test is known to word a line differently from the
     * oracle, keyed `<transcript name>:<line number of the step>`. At such a step the engine
     * must give exactly the [Divergence.engineLine]; everything else at the step, and every
     * other step, must match the transcript. An entry that names no step, or whose
     * [Divergence.oracleLine] the step does not expect exactly once, fails the test, so the
     * list cannot outlive the difference it records. Empty for an engine that conforms.
     */
    protected open val knownDivergences: Map<String, Divergence>
        get() = emptyMap()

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

    private fun parseTranscript(name: String): List<Step> {
        val resource: URL =
            checkNotNull(GoldenTranscriptContract::class.java.getResource("/golden/$name.transcript")) {
                "no transcript named $name"
            }
        val records: List<String> = resource.readText().lines().dropLastWhile(String::isEmpty)
        val steps: MutableList<Step> = mutableListOf()
        records.forEachIndexed { index: Int, record: String ->
            when (record.firstOrNull()) {
                '#' -> Unit
                '!' -> steps.add(Step(index + 1, record, isDirective = true, expected = emptyList()))
                '>' ->
                    steps.add(Step(index + 1, framed(record), isDirective = false, expected = emptyList()))
                '=' -> {
                    val step: Step = steps.removeLast()
                    steps.add(step.copy(expected = step.expected + framed(record)))
                }
                else -> fail("$name:${index + 1}: unknown record: $record")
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
            // `!new <discs> [<start> <goal>]`: peg 1 to peg 3 unless the pegs are given.
            val numbers: List<Int> = argument.split(' ').map(String::toInt)
            val (startPeg: Int, goalPeg: Int) = if (numbers.size == 3) numbers.drop(1) else listOf(1, 3)
            val existing: HanoiEngine? = engines.singleOrNull()
            if (existing == null) {
                engines.add(createEngine(discCount = numbers[0]))
            }
            if (existing != null || startPeg != 1 || goalPeg != 3) {
                engines.single().newGame(numbers[0], startPeg, goalPeg)
            }
            return stateLines(engines.single())
        }
        val engine: HanoiEngine = engines.single()
        return when (verb) {
            "!save" -> {
                // A refused save (outside peg 1 to peg 3) says why and saves nothing.
                val message: String =
                    try {
                        engine.saveRecipe(argument).message
                    } catch (refused: IllegalStateException) {
                        refused.message.orEmpty()
                    }
                listOf(message, "[recipes]") + engine.recipes.map(::recipeLine)
            }
            "!truncate" -> {
                engine.truncateTo(argument.toInt())
                stateLines(engine)
            }
            "!board-after" -> engine.boardAfter(argument.toInt()).textLines
            else -> fail("unknown directive: ${step.input}")
        }
    }

    /**
     * The names of the transcripts on the classpath, sorted. They are a directory when the test
     * kit is on the classpath as class and resource folders, and entries of a jar otherwise.
     */
    private fun transcriptNames(): List<String> {
        val directory: URL =
            checkNotNull(GoldenTranscriptContract::class.java.getResource("/golden")) {
                "no golden resources on the test classpath"
            }
        val fileNames: List<String> =
            when (val connection: Any = directory.openConnection()) {
                is JarURLConnection ->
                    connection.jarFile
                        .entries()
                        .asSequence()
                        .map { entry: JarEntry -> entry.name }
                        .filter { entryName: String -> entryName.startsWith("golden/") }
                        .map { entryName: String -> entryName.removePrefix("golden/") }
                        .toList()
                else ->
                    Files.list(Paths.get(directory.toURI())).use { paths: Stream<Path> ->
                        paths.map { path: Path -> path.fileName.toString() }.toList()
                    }
            }
        return fileNames
            .filter { fileName: String -> fileName.endsWith(".transcript") }
            .map { fileName: String -> fileName.removeSuffix(".transcript") }
            .sorted()
    }

    /**
     * What [step] of the transcript [name] must print: the oracle's lines, with the one line of
     * a known divergence replaced. A divergence that applies is struck from [unusedDivergences].
     */
    private fun expectedOf(name: String, step: Step, unusedDivergences: MutableSet<String>): List<String> {
        val key: String = "$name:${step.lineNumber}"
        val divergence: Divergence = knownDivergences[key] ?: return step.expected
        unusedDivergences.remove(key)
        assertEquals(
            1,
            step.expected.count { line: String -> line == divergence.oracleLine },
            "$key: the transcript does not expect '${divergence.oracleLine}' exactly once",
        )
        return step.expected.map { line: String ->
            if (line == divergence.oracleLine) divergence.engineLine else line
        }
    }

    @Test
    fun everyTranscriptReplaysExactly() {
        val names: List<String> = transcriptNames()
        assertEquals(EXPECTED_TRANSCRIPTS, names)
        val unusedDivergences: MutableSet<String> = knownDivergences.keys.toMutableSet()
        // Every step that differs is reported, not only the first.
        val mismatches: MutableList<String> = mutableListOf()
        for (name: String in names) {
            val steps: List<Step> = parseTranscript(name)
            assertTrue(steps.isNotEmpty(), "$name has no steps")
            val engines: MutableList<HanoiEngine> = mutableListOf()
            for (step: Step in steps) {
                val expected: String = expectedOf(name, step, unusedDivergences).joinToString("\n")
                val actual: String = run(step, engines).joinToString("\n")
                if (expected != actual) {
                    mismatches.add(
                        "$name:${step.lineNumber}: after '${step.input}'\n" +
                            "--- expected\n$expected\n--- but was\n$actual",
                    )
                }
            }
        }
        assertEquals("", mismatches.joinToString("\n\n"))
        assertEquals(emptySet(), unusedDivergences, "known divergences that name no step")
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
                "start-and-goal-pegs",
            )
    }
}
