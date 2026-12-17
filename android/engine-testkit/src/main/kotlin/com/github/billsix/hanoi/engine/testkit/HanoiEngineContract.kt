package com.github.billsix.hanoi.engine.testkit

import com.github.billsix.hanoi.engine.ApplyResult
import com.github.billsix.hanoi.engine.Binding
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The engine through its interface. The scenarios are those of `python/tests/test_hanoicli.py`,
 * driven through [HanoiEngine] instead of the text front-end's prompts, plus the typed methods a
 * graphical front-end uses.
 *
 * Abstract: the test class of each engine module extends it and supplies [createEngine], so
 * every engine answers the same cases.
 */
abstract class HanoiEngineContract {
    /** A new engine of the implementation under test, with a fresh game of [discCount] discs. */
    protected abstract fun createEngine(discCount: Int): HanoiEngine

    /** Runs each of [lines] as a text command and returns everything printed. */
    protected fun drive(engine: HanoiEngine, lines: List<String>): List<String> =
        lines.flatMap { line: String ->
            val result: CommandResult = engine.runCommand(line)
            result.lines + result.teachingLines
        }

    private fun wonState(engine: HanoiEngine): WinState.Won = assertIs<WinState.Won>(engine.winState)

    // --- Basic play --------------------------------------------------------------

    @Test
    fun newGameChoosesTheStartAndGoalPegs() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(Pair(1, 3), Pair(engine.startPeg, engine.goalPeg))
        assertEquals("Goal: move all 3 discs from peg 1 to peg 3", engine.goalText)
        engine.newGame(2, startPeg = 2, goalPeg = 1)
        assertEquals(Pair(2, 1), Pair(engine.startPeg, engine.goalPeg))
        assertEquals("Goal: move all 2 discs from peg 2 to peg 1", engine.goalText)
        // The pegs keep their places: the tower stands on the centre peg.
        assertEquals(listOf(2, 1), engine.board.pegs[1].discs)
        for (move: String in listOf("2 3", "2 1", "3 1")) {
            engine.runCommand(move)
        }
        wonState(engine)
        // A game from any pegs is saved; the recipe and its default name carry the pegs.
        assertEquals("solve-2-2to1", engine.defaultRecipeName)
        val saved: SaveResult = engine.saveRecipe(engine.defaultRecipeName)
        assertEquals(
            Recipe("solve-2-2to1", 2, listOf(Move(2, 3), Move(2, 1), Move(3, 1)), 2, 1),
            saved.recipe,
        )
        val same: IllegalArgumentException =
            assertFailsWith<IllegalArgumentException> { engine.newGame(1, startPeg = 1, goalPeg = 1) }
        assertEquals("The start and goal pegs must be different pegs.", same.message)
        assertEquals(Pair(2, 1), Pair(engine.startPeg, engine.goalPeg)) // the game is unchanged
    }

    @Test
    fun freshEngineState() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(3, engine.discCount)
        assertEquals(Labelling.ONE_TWO_THREE, engine.labelling)
        assertEquals(0, engine.moveCount)
        assertEquals(7, engine.optimalMoveCount)
        assertEquals(WinState.InProgress, engine.winState)
        assertFalse(engine.hasWonThisSession)
        assertEquals(emptyList(), engine.history)
        assertEquals(emptyList(), engine.recipes)
        assertEquals("solve-3-1to3", engine.defaultRecipeName)
        assertTrue("Never place a larger disc on a smaller one." in engine.howToPlayText)
        assertEquals(listOf(Move(1, 2), Move(1, 3)), engine.validMoves)
        assertEquals("Valid moves: 1 -> 2, 1 -> 3", engine.validMovesText)
        assertEquals(
            listOf(
                PegState(1, 1, listOf(3, 2, 1)),
                PegState(2, 2, emptyList()),
                PegState(3, 3, emptyList()),
            ),
            engine.board.pegs,
        )
        assertEquals("  1         2         3  ", engine.board.textLines.last())
    }

    @Test
    fun discCountMustBeInRange() {
        assertFailsWith<IllegalArgumentException> { createEngine(discCount = 0) }
        val engine: HanoiEngine = createEngine(discCount = 1)
        assertFailsWith<IllegalArgumentException> { engine.newGame(31) }
        assertEquals(1, engine.discCount)
    }

    @Test
    fun winningThreeDiscSequenceOptimal() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(emptyList(), drive(engine, WIN_3_OPTIMAL))
        val won: WinState.Won = wonState(engine)
        assertEquals(7, won.moveCount)
        assertEquals(7, won.optimalMoveCount)
        assertTrue(won.firstWinOfSession)
        assertEquals("Congratulations — you solved it in 7 moves!", won.celebrationLines[0])
        assertEquals("Optimal — the fewest possible for 3 discs.", won.celebrationLines[1])
        assertEquals(5, won.celebrationLines.size)
        assertEquals(listOf(3, 2, 1), engine.board.pegs[2].discs)
    }

    @Test
    fun winningWithExtraMovesReportsDiff() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        drive(engine, listOf("1 2", "2 1") + WIN_3_OPTIMAL)
        val lines: List<String> = wonState(engine).celebrationLines
        assertEquals("Congratulations — you solved it in 9 moves!", lines[0])
        assertEquals("That is 2 more than the optimal 7 for 3 discs.", lines[1])
    }

    @Test
    fun recipeTeachingShownOnlyOnFirstWin() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        assertTrue(wonState(engine).firstWinOfSession)
        assertTrue(engine.hasWonThisSession)

        engine.newGame(2)
        assertEquals(WinState.InProgress, engine.winState)
        assertTrue(engine.hasWonThisSession)
        drive(engine, WIN_2_OPTIMAL)
        val second: WinState.Won = wonState(engine)
        assertFalse(second.firstWinOfSession)
        assertEquals(
            listOf(
                "Congratulations — you solved it in 3 moves!",
                "Optimal — the fewest possible for 2 discs.",
            ),
            second.celebrationLines,
        )
    }

    @Test
    fun historyCommandListsTheRunningTally() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(
            listOf("History — 0 moves (optimal 7, default 1-2-3 labels):", "  (no moves yet)"),
            drive(engine, listOf("history")),
        )
        assertEquals(
            listOf(
                "History — 2 moves (optimal 7, default 1-2-3 labels):",
                "1. 1 -> 3",
                "2. 1 -> 2",
            ),
            drive(engine, listOf("1 3", "1 2", "history")),
        )
        assertEquals(
            listOf(HistoryEntry(1, Move(1, 3), "1. 1 -> 3"), HistoryEntry(2, Move(1, 2), "2. 1 -> 2")),
            engine.history,
        )
    }

    @Test
    fun illegalMoves() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(listOf("Peg 2 is empty — nothing to move."), drive(engine, listOf("2 1")))
        assertEquals(
            listOf("Can't put disc 2 on disc 1 — larger on smaller."),
            drive(engine, listOf("1 3", "1 3")),
        )
        assertEquals(1, engine.moveCount)
    }

    @Test
    fun typedMoveRejections() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(
            MoveResult.Rejected(
                MoveRejection.LABEL_OUT_OF_RANGE,
                "move labels must be 1, 2, or 3 — got 4 and 1",
            ),
            engine.move(4, 1),
        )
        assertEquals(
            MoveResult.Rejected(MoveRejection.SAME_PEG, "can't move from peg 1 to itself"),
            engine.move(1, 1),
        )
        assertEquals(
            MoveResult.Rejected(MoveRejection.SOURCE_EMPTY, "Peg 2 is empty — nothing to move."),
            engine.move(2, 1),
        )
        assertEquals(
            MoveResult.Moved(Move(1, 3), null, WinState.InProgress),
            engine.move(1, 3),
        )
        assertEquals(
            MoveResult.Rejected(
                MoveRejection.LARGER_ON_SMALLER,
                "Can't put disc 2 on disc 1 — larger on smaller.",
            ),
            engine.move(1, 3),
        )
        assertEquals(1, engine.moveCount)
        assertEquals(listOf(Move(1, 2), Move(3, 1), Move(3, 2)), engine.validMoves)
    }

    @Test
    fun typedMoveUnderARelabellingCarriesTheRebinding() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(
            "Relabelled: physical pegs 1,2,3 now show as 1,3,2.",
            engine.relabel(Labelling.ONE_THREE_TWO),
        )
        val moved: MoveResult.Moved = assertIs<MoveResult.Moved>(engine.move(1, 2))
        assertEquals(Move(1, 3), moved.physicalMove)
        val view: RebindingView = assertNotNull(moved.rebinding)
        assertEquals("Move (your labels)", view.leftHeader)
        assertEquals(listOf(Move(1, 2)), view.labelMoves)
        assertEquals(listOf(Binding(1, 1), Binding(2, 3), Binding(3, 2)), view.bindings)
        assertEquals(listOf(Move(1, 3)), view.reboundMoves)
        assertEquals(emptyList(), engine.runCommand("2 1").lines)
        assertEquals(5, view.textLines.size)
        // Valid moves are in the current labels: the small disc is on the peg labelled 2.
        engine.runCommand("1 2")
        assertEquals("Valid moves: 1 -> 3, 2 -> 1, 2 -> 3", engine.validMovesText)
    }

    @Test
    fun relabelChangesLabelDigitsAndAddsTheReferenceRow() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(1, engine.board.textLines.count { line: String -> line == REFERENCE_ROW })
        assertEquals(
            listOf("Relabelled: physical pegs 1,2,3 now show as 3,2,1."),
            drive(engine, listOf("relabel 3 2 1")),
        )
        assertEquals(Labelling.THREE_TWO_ONE, engine.labelling)
        val lines: List<String> = engine.board.textLines
        assertEquals("  3         2         1  ", lines[lines.size - 2])
        assertEquals(REFERENCE_ROW, lines.last())
        assertEquals(listOf(3, 2, 1), engine.board.pegs.map { peg: PegState -> peg.label })
        // Relabelling moves no disc.
        assertEquals(listOf(3, 2, 1), engine.board.pegs[0].discs)
        assertEquals(0, engine.moveCount)
    }

    @Test
    open fun helpParseErrorQuitAndEmpty() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        val help: List<String> = drive(engine, listOf("help"))
        assertEquals("Commands:", help.first())
        assertEquals(12, help.size)
        assertTrue(help.any { line: String -> "relabel" in line })
        assertEquals(
            listOf("unrecognised command: 'wat'. Type 'help' for the command list."),
            drive(engine, listOf("wat")),
        )
        assertEquals(CommandResult(emptyList(), emptyList(), quit = true), engine.runCommand("quit"))
        assertEquals(CommandResult(emptyList(), emptyList(), quit = false), engine.runCommand(""))
    }

    // --- Recipes -----------------------------------------------------------------

    @Test
    fun saveCommandOnlyGivesGuidance() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        assertEquals(
            listOf(
                "Save only works after winning a game. Keep playing — you'll be prompted to " +
                    "name the recipe when you finish.",
            ),
            drive(engine, listOf("save mid-game")),
        )
        assertEquals(emptyList(), engine.recipes)
    }

    @Test
    fun saveAfterWinningThenListAndShow() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        assertEquals(listOf("No recipes saved yet."), drive(engine, listOf("list")))
        drive(engine, WIN_2_OPTIMAL)
        val expected: Recipe = Recipe("win-2", 2, listOf(Move(1, 2), Move(1, 3), Move(2, 3)))
        assertEquals(
            SaveResult(expected, overwrote = false, message = "Saved recipe 'win-2'."),
            engine.saveRecipe("win-2"),
        )
        assertEquals(
            "Saved recipe 'solve-2-1to3'.",
            engine.saveRecipe(engine.defaultRecipeName).message,
        )
        assertEquals(expected, engine.recipe("win-2"))
        assertNull(engine.recipe("ghost"))
        assertEquals(listOf("solve-2-1to3", "win-2"), engine.recipes.map { recipe: Recipe -> recipe.name })
        assertEquals(
            listOf(
                "Saved recipes:",
                "  solve-2-1to3  (2 discs, peg 1 to peg 3, 3 moves)",
                "  win-2         (2 discs, peg 1 to peg 3, 3 moves)",
            ),
            drive(engine, listOf("list")),
        )
        assertEquals(
            listOf(
                "Recipe 'win-2' (2 discs, peg 1 to peg 3, 3 moves):",
                "  step 1: 1 -> 2",
                "  step 2: 1 -> 3",
                "  step 3: 2 -> 3",
            ),
            drive(engine, listOf("show win-2")),
        )
    }

    @Test
    fun overwritingRecipeNameSaysSo() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        assertEquals("Saved recipe 'dup'.", engine.saveRecipe("dup").message)
        engine.newGame(2)
        drive(engine, WIN_2_OPTIMAL)
        val second: SaveResult = engine.saveRecipe("dup")
        assertTrue(second.overwrote)
        assertEquals("Overwrote recipe 'dup'.", second.message)
        assertEquals(1, engine.recipes.size)
    }

    @Test
    fun unknownRecipeErrors() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        val message: List<String> = listOf("No recipe named 'ghost'. Try 'list' to see saved recipes.")
        assertEquals(message, drive(engine, listOf("apply ghost")))
        assertEquals(message, drive(engine, listOf("show ghost")))
        assertEquals(ApplyResult.NotFound("ghost", message), engine.applyRecipe("ghost"))
    }

    @Test
    fun compareSetsTwoRecipesSideBySideUnderTheRenaming() {
        val engine: HanoiEngine = createEngine(discCount = 1)
        drive(engine, listOf("1 3"))
        engine.saveRecipe("a")
        engine.newGame(1, startPeg = 2, goalPeg = 1)
        drive(engine, listOf("2 1"))
        engine.saveRecipe("b")
        val expected: List<String> =
            listOf(
                "Comparing 'a' (peg 1 to peg 3) with 'b' (peg 2 to peg 1), 1 discs:",
                "  Renaming:",
                "    a       b",
                "    -----   -----",
                "    peg 1   peg 2",
                "    peg 2   peg 3",
                "    peg 3   peg 1",
                "  Variables (I = initial, T = temporary, G = goal):",
                "    a       b",
                "    -----   -----",
                "    I = 1   I = 2",
                "    T = 2   T = 3",
                "    G = 3   G = 1",
                "  Rebinding (in the first recipe's letters):",
                "    I -> T",
                "    T -> G",
                "    G -> I",
                "  a           b",
                "  ---------   ---------",
                "  1: 1 -> 3   1: 2 -> 1",
                "  Every move matches under the renaming.",
            )
        assertEquals(expected, drive(engine, listOf("compare a b")))
        val compared: CompareResult.Compared = assertIs<CompareResult.Compared>(engine.compareRecipes("a", "b"))
        assertEquals(listOf(2, 3, 1), compared.renaming)
        assertEquals(0, compared.differing)
        assertEquals(expected, compared.lines)
        // Each peg number in its role's colour: I (peg 1 of a, peg 2 of b) is 1, G (3 and 1) is 3.
        assertEquals(
            listOf(
                listOf(
                    ComparisonSegment("1: ", 0),
                    ComparisonSegment("1", 1),
                    ComparisonSegment(" -> ", 0),
                    ComparisonSegment("3", 3),
                ),
            ),
            compared.firstMoves,
        )
        assertEquals(
            listOf(
                listOf(
                    ComparisonSegment("1: ", 0),
                    ComparisonSegment("2", 1),
                    ComparisonSegment(" -> ", 0),
                    ComparisonSegment("1", 3),
                ),
            ),
            compared.secondMoves,
        )
        assertEquals(listOf(ComparisonSegment("peg 3", 3), ComparisonSegment("peg 1", 3)), compared.renamingRows[2])
        // The roles as variables, each in its role's colour: T is peg 2 of a and peg 3 of b.
        assertEquals(listOf(ComparisonSegment("T = 2", 2), ComparisonSegment("T = 3", 2)), compared.bindingRows[1])
        // The renaming in a's letters: a's I peg (1) becomes peg 2, which is a's T.
        assertEquals(listOf(ComparisonSegment("I", 1), ComparisonSegment("T", 2)), compared.rebindingRows[0])
        assertEquals("Every move matches under the renaming.", compared.summary)
        val step: List<ComparisonSegment> = compared.steps[0]
        assertEquals(
            "Step 1: 'a' 1 -> 3, renamed 2 -> 1; 'b' 2 -> 1.",
            step.joinToString("") { segment: ComparisonSegment -> segment.text },
        )
        // The renamed peg 1 takes the colour of peg 3, the first-recipe peg it came from.
        assertEquals(ComparisonSegment("1", 3), step[7])
        assertEquals(
            listOf("No two saved recipes are named in 'a ghost'. Try 'list' to see saved recipes."),
            drive(engine, listOf("compare a ghost")),
        )
        assertEquals(
            CompareResult.NotFound("ghost", listOf("No recipe named 'ghost'. Try 'list' to see saved recipes.")),
            engine.compareRecipes("a", "ghost"),
        )
    }

    @Test
    fun compareRefusesDifferentDiscCounts() {
        val engine: HanoiEngine = createEngine(discCount = 1)
        drive(engine, listOf("1 3"))
        engine.saveRecipe("one")
        engine.newGame(2)
        drive(engine, WIN_2_OPTIMAL)
        engine.saveRecipe("two")
        val refusal: List<String> = listOf("Only recipes of the same disc count can be compared.")
        assertEquals(refusal, drive(engine, listOf("compare one two")))
        assertEquals(CompareResult.Refused(refusal), engine.compareRecipes("one", "two"))
    }

    @Test
    fun applyReplaysRecipeOnFreshGame() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        engine.saveRecipe("two")
        engine.newGame(2)
        assertEquals(
            listOf(
                "Applying recipe 'two' (3 moves):",
                "  step 1: 1 -> 2",
                "  step 2: 1 -> 3",
                "  step 3: 2 -> 3",
                "Done.",
            ),
            drive(engine, listOf("apply two")),
        )
        val won: WinState.Won = wonState(engine)
        assertEquals(3, won.moveCount)
        assertFalse(won.firstWinOfSession)
        assertEquals(3, engine.history.size)
    }

    @Test
    fun workedExampleRelabelThenApply() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        engine.saveRecipe("solve-2-from-1-to-3")
        engine.newGame(3)
        engine.relabel(Labelling.ONE_THREE_TWO)

        val applied: ApplyResult.Applied =
            assertIs<ApplyResult.Applied>(engine.applyRecipe("solve-2-from-1-to-3"))
        assertEquals("Applying recipe 'solve-2-from-1-to-3' (3 moves):", applied.lines.first())
        assertEquals("Done.", applied.lines.last())
        // Under a relabelling the table lists every move, so there is no per-step log.
        assertFalse(applied.lines.any { line: String -> "step 1:" in line })
        assertNull(applied.stoppedMessage)
        assertEquals(WinState.InProgress, applied.winState)
        assertEquals(listOf(Move(1, 3), Move(1, 2), Move(3, 2)), applied.appliedMoves)
        assertEquals(applied.appliedMoves, engine.history.map { entry: HistoryEntry -> entry.move })

        val view: RebindingView = assertNotNull(applied.rebinding)
        assertEquals("Recipe (its labels)", view.leftHeader)
        assertEquals(applied.recipe.moves, view.labelMoves)
        assertEquals(applied.appliedMoves, view.reboundMoves)
        assertEquals(view.textLines, applied.lines.subList(2, 2 + view.textLines.size))

        assertEquals(
            listOf(
                "  |         |         |  ",
                "  |         |         |  ",
                "  |         *         |  ",
                "*****      ***        |  ",
                "=========================",
                "  1         3         2  ",
                REFERENCE_ROW,
            ),
            engine.board.textLines,
        )
    }

    @Test
    fun applyStopsAndKeepsTheMovesMade() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        engine.saveRecipe("two")
        engine.newGame(1)
        val applied: ApplyResult.Applied = assertIs<ApplyResult.Applied>(engine.applyRecipe("two"))
        assertNull(applied.rebinding)
        assertEquals(listOf(Move(1, 2)), applied.appliedMoves)
        assertEquals("recipe move '1 -> 3': peg 1 (physical 1) is empty.", applied.stoppedMessage)
        assertEquals(
            listOf(
                "Applying recipe 'two' (3 moves):",
                "  step 1: 1 -> 2",
                "  step 2: stopped — recipe move '1 -> 3': peg 1 (physical 1) is empty.",
            ),
            applied.lines,
        )
        assertEquals(1, engine.moveCount)
    }

    @Test
    fun recipeCapturedUnderRelabelReplaysUnderDefault() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, listOf("relabel 3 2 1", "3 2", "3 1", "2 1"))
        wonState(engine)
        engine.saveRecipe("captured-under-relabel")
        engine.newGame(2)
        assertEquals(Labelling.ONE_TWO_THREE, engine.labelling)
        drive(engine, listOf("apply captured-under-relabel"))
        assertEquals(3, wonState(engine).moveCount)
    }

    @Test
    fun completionsUseTheSavedNames() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        assertEquals(COMMAND_VERBS, engine.completions("", "").toSet())
        assertEquals(listOf("apply"), engine.completions("ap", "ap"))
        assertEquals(listOf("save", "show"), engine.completions("s", "s"))
        engine.saveRecipe("solve-2")
        engine.saveRecipe("other")
        assertEquals(listOf("other", "solve-2"), engine.completions("apply ", ""))
        assertEquals(listOf("solve-2"), engine.completions("apply so", "so"))
        assertEquals(listOf("other"), engine.completions("show ot", "ot"))
        assertEquals(listOf("other", "solve-2"), engine.completions("compare solve-2 ", ""))
        assertEquals(emptyList(), engine.completions("save so", "so"))
        assertEquals(emptyList(), engine.completions("save ", ""))
    }

    // --- History review ------------------------------------------------------------

    @Test
    fun boardAfterAndTruncate() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, WIN_2_OPTIMAL)
        assertEquals(engine.board, engine.boardAfter(3))
        assertEquals(engine.board, engine.boardAfter(99))
        assertEquals(listOf(listOf(2), listOf(1), emptyList()), engine.boardAfter(1).pegs.map { peg: PegState -> peg.discs })
        assertEquals(1, engine.boardAfter(1).moveCount)
        assertEquals(0, engine.boardAfter(-1).moveCount)
        // Reviewing changes nothing.
        assertEquals(3, engine.moveCount)

        engine.truncateTo(1)
        assertEquals(WinState.InProgress, engine.winState)
        assertTrue(engine.hasWonThisSession)
        assertEquals(1, engine.moveCount)
        assertEquals(listOf(HistoryEntry(1, Move(1, 2), "1. 1 -> 2")), engine.history)

        drive(engine, listOf("1 3", "2 3"))
        assertFalse(wonState(engine).firstWinOfSession)
    }

    @Test
    fun boardAfterUsesTheCurrentLabelling() {
        val engine: HanoiEngine = createEngine(discCount = 2)
        drive(engine, listOf("1 2"))
        engine.relabel(Labelling.TWO_ONE_THREE)
        assertEquals(Labelling.TWO_ONE_THREE, engine.boardAfter(0).labelling)
        assertEquals(listOf(2, 1, 3), engine.boardAfter(0).pegs.map { peg: PegState -> peg.label })
    }

    private companion object {
        /** The keyword commands of the text grammar, which complete on the first word. */
        val COMMAND_VERBS: Set<String> =
            setOf("relabel", "save", "apply", "show", "compare", "list", "history", "help", "quit")

        /** The optimal 3-disc solve under the default labelling. */
        val WIN_3_OPTIMAL: List<String> = listOf("1 3", "1 2", "3 2", "1 3", "2 1", "2 3", "1 3")

        /** The optimal 2-disc solve under the default labelling. */
        val WIN_2_OPTIMAL: List<String> = listOf("1 2", "1 3", "2 3")

        /** The physical-number row of a 3-disc text board. */
        const val REFERENCE_ROW: String = "  1         2         3  "
    }
}
