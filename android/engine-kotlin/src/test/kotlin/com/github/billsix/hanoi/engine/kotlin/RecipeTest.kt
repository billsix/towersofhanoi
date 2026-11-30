package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The recipe layer and the session: ported from `python/tests/test_recipe.py` and the doctests
 * of `recipe.py` and `engine.py`.
 */
class RecipeTest {
    /**
     * Plays [moves], typed in labels under [labelling], on [game], recording each in
     * default-label space as the session does.
     */
    private fun playLabelled(
        game: HanoiGame,
        labelling: Labelling,
        moves: List<Move>,
        recorder: Recorder,
    ) {
        for (move: Move in moves) {
            val towers: TowerMove = assertNotNull(labelling.labelsToTowers(move.from, move.to))
            assertTrue(game.makeMove(towers), "move ${move.from}->${move.to} is illegal here")
            recorder.record(towers.fromPeg + 1, towers.toPeg + 1)
        }
    }

    /** The 2-disc solve recorded under the default labelling. */
    private fun solveTwoRecipe(name: String): Recipe {
        val game: HanoiGame = HanoiGame(2)
        val recorder: Recorder = Recorder()
        playLabelled(game, Labelling.ONE_TWO_THREE, SOLVE_2, recorder)
        assertTrue(game.isWon())
        return recorder.toRecipe(name, 2)
    }

    private fun towersOf(results: List<StepResult>): List<TowerMove> =
        results.map { result: StepResult ->
            val applied: StepResult.Applied = assertIs<StepResult.Applied>(result)
            TowerMove(applied.fromPeg, applied.toPeg)
        }

    // --- The recipe -> physical-peg rebinding --------------------------------

    @Test
    fun rebindingCoversAllSixLabellings() {
        for (labelling: Labelling in Labelling.entries) {
            val pairs: List<Binding> = rebinding(labelling)
            assertEquals(listOf(1, 2, 3), pairs.map { binding: Binding -> binding.label })
            assertEquals(listOf(1, 2, 3), pairs.map { binding: Binding -> binding.peg }.sorted())
        }
        assertEquals(
            listOf(Binding(1, 1), Binding(2, 2), Binding(3, 3)),
            rebinding(Labelling.ONE_TWO_THREE),
        )
        assertEquals(
            listOf(Binding(1, 1), Binding(2, 3), Binding(3, 2)),
            rebinding(Labelling.ONE_THREE_TWO),
        )
    }

    @Test
    fun reboundMovesFollowTheLabelling() {
        assertEquals(SOLVE_2, reboundMoves(SOLVE_2, Labelling.ONE_TWO_THREE))
        assertEquals(
            listOf(Move(1, 3), Move(1, 2), Move(3, 2)),
            reboundMoves(SOLVE_2, Labelling.ONE_THREE_TWO),
        )
        assertEquals(listOf(Move(3, 2)), reboundMoves(listOf(Move(2, 3)), Labelling.ONE_THREE_TWO))
    }

    @Test
    fun formatRebindingEmptyUnderDefault() {
        assertEquals(emptyList(), formatRebinding(Labelling.ONE_TWO_THREE))
    }

    @Test
    fun formatRebindingShowsTheMappingWhenRelabelled() {
        val joined: String = formatRebinding(Labelling.ONE_THREE_TWO).joinToString("\n")
        assertTrue("label 2 -> peg 3" in joined)
        assertTrue("label 3 -> peg 2" in joined)
    }

    @Test
    fun formatRebindingTableEmptyUnderDefault() {
        assertEquals(emptyList(), formatRebindingTable(SOLVE_2, Labelling.ONE_TWO_THREE))
    }

    @Test
    fun formatRebindingTableHasAllThreePanels() {
        assertEquals(
            listOf(
                "  Recipe (its labels)   Rebinding          Rebound (pegs)",
                "  -------------------   ----------------   --------------",
                "  1: 1 -> 2             label 1 -> peg 1   1: 1 -> 3",
                "  2: 1 -> 3             label 2 -> peg 3   2: 1 -> 2",
                "  3: 2 -> 3             label 3 -> peg 2   3: 3 -> 2",
            ),
            formatRebindingTable(SOLVE_2, Labelling.ONE_THREE_TWO),
        )
    }

    @Test
    fun formatRebindingTableCustomLeftHeaderForAMove() {
        val joined: String =
            formatRebindingTable(listOf(Move(2, 3)), Labelling.ONE_THREE_TWO, "Move (your labels)")
                .joinToString("\n")
        assertTrue("Move (your labels)" in joined)
        assertTrue("1: 2 -> 3" in joined)
        assertTrue("1: 3 -> 2" in joined)
    }

    @Test
    fun moveTeachingLinesOnlyForARelabelledSuccessfulMove() {
        val registry: RecipeRegistry = RecipeRegistry()
        val plain: GameSession = GameSession(3, registry)
        val move: MoveCmd = MoveCmd(1, 2)
        assertEquals(emptyList(), plain.moveTeachingLines(move, plain.dispatch(move)))

        val relabelled: GameSession = GameSession(3, registry)
        relabelled.dispatch(RelabelCmd(listOf(1, 3, 2)))
        val lines: List<String> = relabelled.moveTeachingLines(move, relabelled.dispatch(move))
        assertTrue(lines.any { line: String -> "Move (your labels)" in line })

        val rejected: GameSession = GameSession(3, registry)
        rejected.dispatch(RelabelCmd(listOf(1, 3, 2)))
        val bad: MoveCmd = MoveCmd(2, 3) // label 2 is an empty peg on a fresh board
        assertEquals(emptyList(), rejected.moveTeachingLines(bad, rejected.dispatch(bad)))
    }

    // --- Recorder, registry, replay -------------------------------------------

    @Test
    fun recorderRecordsTruncatesAndResets() {
        val recorder: Recorder = Recorder()
        recorder.record(1, 3)
        recorder.record(1, 2)
        assertEquals(
            Recipe("two-moves", 2, listOf(Move(1, 3), Move(1, 2))),
            recorder.toRecipe("two-moves", 2),
        )
        recorder.record(3, 2)
        recorder.truncate(1)
        assertEquals(listOf(Move(1, 3)), recorder.defaultMoves)
        recorder.reset()
        assertEquals(emptyList(), recorder.defaultMoves)
    }

    @Test
    fun registrySavesAndLooksUp() {
        val registry: RecipeRegistry = RecipeRegistry()
        registry.save(Recipe("foo", 2, listOf(Move(1, 3))))
        registry.save(Recipe("bar", 3, emptyList()))
        assertNull(registry.get("baz"))
        assertEquals(listOf("bar", "foo"), registry.names())
        assertTrue("foo" in registry)
        assertFalse("baz" in registry)
        assertEquals(2, registry.size)
    }

    @Test
    fun replayDefaultMovesRebuildsTheBoard() {
        val game: HanoiGame = replayDefaultMoves(2, listOf(Move(1, 2), Move(1, 3)))
        assertEquals(listOf(emptyList(), listOf(1), listOf(2)), game.towers)
        assertEquals(2, game.currentMoves)
        assertEquals(listOf(listOf(2, 1), emptyList(), emptyList()), replayDefaultMoves(2, emptyList()).towers)
        assertFailsWith<IllegalArgumentException> { replayDefaultMoves(2, listOf(Move(2, 1))) }
    }

    @Test
    fun sessionStateAfterAndTruncate() {
        val session: GameSession = GameSession(2, RecipeRegistry())
        for (move: Move in SOLVE_2) {
            session.dispatch(MoveCmd(move.from, move.to))
        }
        assertEquals(listOf(listOf(2), listOf(1), emptyList()), session.stateAfter(1).towers)
        assertTrue(session.isWon())
        assertTrue(session.stateAfter(3).isWon())

        session.truncateTo(0)
        assertFalse(session.isWon())
        assertEquals(0, session.currentMoves)
        assertEquals(emptyList(), session.recorder.defaultMoves)
    }

    // --- Applying a recipe -----------------------------------------------------

    @Test
    fun applyRecipeSameLabelling() {
        val recipe: Recipe = solveTwoRecipe("solve2")
        val game: HanoiGame = HanoiGame(2)
        val results: List<StepResult> = apply(recipe, game, Labelling.ONE_TWO_THREE)
        assertTrue(results.all { result: StepResult -> result is StepResult.Applied })
        assertEquals(listOf(emptyList(), emptyList(), listOf(2, 1)), game.towers)
        assertEquals(3, game.currentMoves)
    }

    @Test
    fun recipeNormalisesToDefaultLabelSpaceAtSaveTime() {
        val game: HanoiGame = HanoiGame(2)
        val recorder: Recorder = Recorder()
        // Under (1,3,2) the typed 1->2, 1->3, 2->3 are the tower moves (0,2), (0,1), (2,1).
        playLabelled(game, Labelling.ONE_THREE_TWO, SOLVE_2, recorder)
        assertEquals(listOf(emptyList(), listOf(2, 1), emptyList()), game.towers)

        val recipe: Recipe = recorder.toRecipe("solve-from-relabel", 2)
        assertEquals(listOf(Move(1, 3), Move(1, 2), Move(3, 2)), recipe.moves)

        val replayed: HanoiGame = HanoiGame(2)
        val results: List<StepResult> = apply(recipe, replayed, Labelling.ONE_TWO_THREE)
        assertEquals(listOf(TowerMove(0, 2), TowerMove(0, 1), TowerMove(2, 1)), towersOf(results))
        assertEquals(listOf(emptyList(), listOf(2, 1), emptyList()), replayed.towers)
    }

    @Test
    fun applyRecipeThroughRelabelSolvesSubproblem() {
        val recipe: Recipe = solveTwoRecipe("solve-2-from-1-to-3")
        val game: HanoiGame = HanoiGame(3)
        assertEquals(listOf(listOf(3, 2, 1), emptyList(), emptyList()), game.towers)

        val results: List<StepResult> = apply(recipe, game, Labelling.ONE_THREE_TWO)
        assertTrue(results.all { result: StepResult -> result is StepResult.Applied })
        // The largest disc has not moved; the top two are on the middle tower.
        assertEquals(listOf(listOf(3), listOf(2, 1), emptyList()), game.towers)
        assertEquals(3, game.currentMoves)
    }

    @Test
    fun applyRecordsPhysicalPegsPerStep() {
        val recipe: Recipe = solveTwoRecipe("r")
        val results: List<StepResult> = apply(recipe, HanoiGame(3), Labelling.ONE_THREE_TWO)
        assertEquals(listOf(TowerMove(0, 2), TowerMove(0, 1), TowerMove(2, 1)), towersOf(results))
        assertEquals(SOLVE_2, results.map { result: StepResult -> result.recipeMove })
    }

    @Test
    fun applyStopsWithExplanationOnIllegalMove() {
        val recipe: Recipe = solveTwoRecipe("r")
        val results: List<StepResult> =
            applySequence(recipe, HanoiGame(1), Labelling.ONE_TWO_THREE).toList()
        assertEquals(2, results.size)
        assertIs<StepResult.Applied>(results[0])
        val failed: StepResult.Failed = assertIs<StepResult.Failed>(results[1])
        assertEquals("recipe move '1 -> 3': peg 1 (physical 1) is empty.", failed.error)
        assertEquals(TowerMove(0, 2), failed.towers)
    }

    @Test
    fun applyRecordsDiscSizeInLargerOnSmallerError() {
        val game: HanoiGame = HanoiGame(3)
        assertTrue(game.makeMove(TowerMove(0, 2)))
        val recipe: Recipe = Recipe("bad", 3, listOf(Move(1, 3)))
        val results: List<StepResult> = apply(recipe, game, Labelling.ONE_TWO_THREE)
        assertEquals(1, results.size)
        val failed: StepResult.Failed = assertIs<StepResult.Failed>(results[0])
        assertEquals(
            "recipe move '1 -> 3': would put disc 2 on disc 1 — larger on smaller.",
            failed.error,
        )
    }

    @Test
    fun applyStopsOnALabelThatDoesNotExist() {
        val recipe: Recipe = Recipe("odd", 3, listOf(Move(1, 4), Move(1, 2)))
        val results: List<StepResult> = apply(recipe, HanoiGame(3), Labelling.ONE_TWO_THREE)
        val failed: StepResult.Failed = assertIs<StepResult.Failed>(results.single())
        assertNull(failed.towers)
        assertEquals(
            "Recipe move '1 -> 4' uses a label that doesn't exist under the current labelling.",
            failed.error,
        )
    }

    @Test
    fun applySequenceIsLazy() {
        val recipe: Recipe = solveTwoRecipe("r")
        val target: HanoiGame = HanoiGame(2)
        val steps: Iterator<StepResult> =
            applySequence(recipe, target, Labelling.ONE_TWO_THREE).iterator()
        assertEquals(listOf(listOf(2, 1), emptyList(), emptyList()), target.towers)
        steps.next()
        assertEquals(listOf(listOf(2), listOf(1), emptyList()), target.towers)
        steps.next()
        assertEquals(listOf(emptyList(), listOf(1), listOf(2)), target.towers)
        steps.next()
        assertEquals(listOf(emptyList(), emptyList(), listOf(2, 1)), target.towers)
        assertFalse(steps.hasNext())
    }

    // --- Dispatch lines that the text grammar cannot reach ----------------------

    @Test
    fun dispatchOfHandBuiltCommands() {
        val session: GameSession = GameSession(3, RecipeRegistry())
        assertEquals(listOf("Label out of range: 4, 1."), session.dispatch(MoveCmd(4, 1)).lines)
        assertEquals(listOf("Invalid move."), session.dispatch(MoveCmd(1, 1)).lines)
        assertEquals(
            listOf("No labelling matches (1, 1, 1)."),
            session.dispatch(RelabelCmd(listOf(1, 1, 1))).lines,
        )
        assertEquals(Labelling.ONE_TWO_THREE, session.labelling)
        assertEquals(DispatchResult(quit = true), session.dispatch(QuitCmd))
        assertEquals(DispatchResult(), session.dispatch(EmptyCmd))
        assertEquals(HELP_TEXT.lines(), session.dispatch(HelpCmd).lines)
    }

    private companion object {
        /** The optimal 2-disc solve under the default labelling. */
        val SOLVE_2: List<Move> = listOf(Move(1, 2), Move(1, 3), Move(2, 3))
    }
}
