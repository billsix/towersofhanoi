package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.ApplyResult
import com.github.billsix.hanoi.engine.Binding
import com.github.billsix.hanoi.engine.CompareResult
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The optimal solution of [discCount] discs from peg [from] to peg [to], in peg numbers. */
internal fun solution(discCount: Int, from: Int = 1, to: Int = 3): List<Move> {
    if (discCount == 0) {
        return emptyList()
    }
    val spare: Int = 6 - from - to
    return solution(discCount - 1, from, spare) + Move(from, to) + solution(discCount - 1, spare, to)
}

/** Taps [moves], given in physical peg numbers, into this session. */
internal fun GameSession.play(moves: List<Move>) {
    moves.forEach { move: Move ->
        tapPeg(move.from)
        tapPeg(move.to)
    }
}

/** A session on a new game of [discCount] discs. */
internal fun newSession(discCount: Int): GameSession = GameSession(createEngine(discCount))

/**
 * A session whose first win is behind it: a one-disc game won and saved as `solve-1`, the
 * teaching dialog closed, then a new game of [discCount] discs.
 */
internal fun sessionWithRecipe(discCount: Int): GameSession {
    val session: GameSession = newSession(1)
    session.play(solution(1))
    session.dismissDialog()
    session.requestSave()
    session.confirmRecipeName("solve-1")
    session.requestNewGame()
    session.chooseDiscCount(discCount)
    return session
}

class TapToMoveTest {
    @Test
    fun firstTapPicksTheSourceAndShowsWhereItsDiscMayGo() {
        val session: GameSession = newSession(3)
        session.tapPeg(1)
        val state: UiState = session.state
        assertEquals(1, state.selectedPeg)
        assertEquals(setOf(2, 3), state.targetPegs)
        assertEquals(Status.FromSelected(1), state.status)
        assertTrue(state.history.isEmpty())
    }

    @Test
    fun tappingThePickedPegAgainPutsTheDiscBack() {
        val session: GameSession = newSession(3)
        session.tapPeg(1)
        session.tapPeg(1)
        assertNull(session.state.selectedPeg)
        assertEquals(Status.Idle, session.state.status)
        assertTrue(session.state.history.isEmpty())
    }

    @Test
    fun secondTapMovesTheDisc() {
        val session: GameSession = newSession(3)
        session.tapPeg(1)
        session.tapPeg(3)
        val state: UiState = session.state
        assertNull(state.selectedPeg)
        assertEquals(Status.Moved(1, 3), state.status)
        assertEquals(listOf(Move(1, 3)), state.history.map { it.move })
        assertEquals(listOf(1), state.board.pegs[2].discs)
    }

    @Test
    fun tappingAnEmptyPegFirstShowsTheEngineReason() {
        val session: GameSession = newSession(3)
        session.tapPeg(2)
        val state: UiState = session.state
        assertNull(state.selectedPeg)
        assertEquals(Status.EngineMessage("Peg 2 is empty — nothing to move.", isError = true), state.status)
        assertTrue(state.history.isEmpty())
    }

    @Test
    fun aLargerDiscOnASmallerOneIsRefusedWithTheEngineReason() {
        val session: GameSession = newSession(3)
        session.play(listOf(Move(1, 2)))
        session.play(listOf(Move(1, 2)))
        val status: Status = session.state.status
        assertTrue(status is Status.EngineMessage && status.isError && "larger on smaller" in status.text)
        assertEquals(1, session.state.history.size)
        assertNull(session.state.selectedPeg)
    }

    @Test
    fun aSolvedBoardTakesNoMove() {
        val session: GameSession = newSession(1)
        session.play(solution(1))
        session.dismissDialog()
        session.tapPeg(3)
        assertNull(session.state.selectedPeg)
        assertEquals(Status.Solved, session.state.status)
        assertEquals(1, session.state.history.size)
    }

    @Test
    fun theKeyboardMoveNamesPegsByTheirCurrentLabels() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.ONE_THREE_TWO)
        session.tapLabel(1)
        session.tapLabel(3)
        assertEquals(listOf(Move(1, 2)), session.state.history.map { it.move })
        assertEquals(Status.Moved(1, 3), session.state.status)
    }

    @Test
    fun cancelSelectionPutsTheDiscBack() {
        val session: GameSession = newSession(3)
        session.tapPeg(1)
        session.cancelSelection()
        assertNull(session.state.selectedPeg)
    }

    @Test
    fun theBoardTakesNoTapWhileADialogIsOpen() {
        val session: GameSession = newSession(3)
        session.showHowToPlay()
        session.tapPeg(1)
        assertNull(session.state.selectedPeg)
        assertTrue(session.state.dialog is DialogState.HowToPlay)
    }

    @Test
    fun everyChangeIsReported() {
        val session: GameSession = newSession(3)
        var changes: Int = 0
        session.onChange = { changes += 1 }
        session.tapPeg(1)
        session.tapPeg(3)
        assertEquals(2, changes)
    }
}

class DisclosureTest {
    @Test
    fun beforeTheFirstWinRelabelAndRecipesAreLocked() {
        val session: GameSession = newSession(2)
        assertFalse(session.state.tierTwoUnlocked)
        assertFalse(session.state.canSave)
        session.relabel(Labelling.THREE_TWO_ONE)
        assertEquals(Labelling.ONE_TWO_THREE, session.state.labelling)
        assertEquals(Status.LockedUntilFirstWin, session.state.status)
        session.requestSave()
        assertNull(session.state.dialog)
        session.viewRecipe("solve-1")
        session.applyRecipe("solve-1")
        assertEquals(Detail.None, session.state.detail)
        assertEquals(Pane.HISTORY, session.state.pane)
    }

    @Test
    fun theFirstWinTeachesRecipesAndUnlocksTierTwo() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        val state: UiState = session.state
        val dialog: DialogState? = state.dialog
        assertTrue(dialog is DialogState.Win && dialog.lines.size == 5)
        assertTrue(state.tierTwoUnlocked)
        assertTrue(state.canSave)
        assertTrue(state.boardSolved)
        assertEquals(
            Status.EngineMessage(
                "Congratulations — you solved it in 3 moves! Optimal — the fewest possible for 2 discs.",
                isError = false,
            ),
            state.status,
        )
    }

    @Test
    fun laterWinsShowTheWinDialogWithoutTheTeachingAndTierTwoStaysUnlocked() {
        val session: GameSession = sessionWithRecipe(2)
        assertTrue(session.state.tierTwoUnlocked)
        assertFalse(session.state.canSave)
        session.play(solution(2))
        val dialog: DialogState? = session.state.dialog
        assertTrue(dialog is DialogState.Win && dialog.lines.size == 2)
        assertTrue(session.state.status is Status.EngineMessage)
        assertTrue(session.state.canSave)
    }

    @Test
    fun relabellingAfterTheFirstWinChangesLabelsAndMovesNoDisc() {
        val session: GameSession = sessionWithRecipe(3)
        session.relabel(Labelling.TWO_THREE_ONE)
        val state: UiState = session.state
        assertEquals(Labelling.TWO_THREE_ONE, state.labelling)
        assertEquals(listOf(2, 3, 1), state.board.pegs.map { it.label })
        assertEquals(listOf(3, 2, 1), state.board.pegs[0].discs)
        assertEquals(
            Status.EngineMessage("Relabelled: physical pegs 1,2,3 now show as 2,3,1.", isError = false),
            state.status,
        )
    }
}

class RecipeFlowTest {
    @Test
    fun savingAWonGameAsksForANamePrefilledWithTheDefault() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        session.requestSave()
        assertEquals(DialogState.NameRecipe("solve-2-1to3", pending = null), session.state.dialog)
        session.confirmRecipeName("  mine  ")
        val state: UiState = session.state
        assertNull(state.dialog)
        assertEquals(listOf("mine"), state.recipes.map { it.name })
        assertEquals(solution(2), state.recipes.single().moves)
        assertEquals(Status.EngineMessage("Saved recipe 'mine'.", isError = false), state.status)
        assertEquals(3, state.history.size)
    }

    @Test
    fun aBlankNameSavesNothing() {
        val session: GameSession = newSession(1)
        session.play(solution(1))
        session.dismissDialog()
        session.requestSave()
        session.confirmRecipeName("   ")
        assertNull(session.state.dialog)
        assertTrue(session.state.recipes.isEmpty())
    }

    @Test
    fun aNewGameAfterAnUnsavedWinOffersTheSaveFirst() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        session.requestNewGame()
        assertEquals(DialogState.ChooseDiscCount(2, 1, 10), session.state.dialog)
        session.chooseDiscCount(3)
        assertEquals(DialogState.OfferSave(NewGame(3)), session.state.dialog)
        session.answerOfferSave(save = true)
        assertEquals(DialogState.NameRecipe("solve-2-1to3", pending = NewGame(3)), session.state.dialog)
        session.confirmRecipeName("solve-2")
        val state: UiState = session.state
        assertNull(state.dialog)
        assertEquals(3, state.discCount)
        assertTrue(state.history.isEmpty())
        assertEquals(listOf("solve-2"), state.recipes.map { it.name })
        assertEquals(Status.EngineMessage("Saved recipe 'solve-2'.", isError = false), state.status)
    }

    @Test
    fun aNewGameCanStartOnAnotherPegAndItsSolutionIsSavedWithItsPegs() {
        val session: GameSession = newSession(2)
        session.requestNewGame()
        session.chooseDiscCount(1, startPeg = 2, goalPeg = 2)
        assertEquals(
            DialogState.ChooseDiscCount(1, 1, 10, 2, 2, "The start and goal pegs must be different pegs."),
            session.state.dialog,
        )
        session.chooseDiscCount(1, startPeg = 2, goalPeg = 1)
        assertNull(session.state.dialog)
        assertEquals("Goal: move the disc from peg 2 to peg 1", session.state.goalText)
        assertEquals(listOf(1), session.state.board.pegs[1].discs) // the centre peg
        session.play(listOf(Move(2, 1)))
        assertTrue(session.state.boardSolved)
        assertTrue(session.state.canSave)
        assertTrue(session.state.dialog is DialogState.Win) // every win, any pegs
        session.dismissDialog()
        session.restartSameSize() // the save is offered at the new-game boundary
        assertEquals(DialogState.OfferSave(NewGame(1, 2, 1)), session.state.dialog)
        session.answerOfferSave(save = true)
        assertEquals(DialogState.NameRecipe("solve-1-2to1", NewGame(1, 2, 1)), session.state.dialog)
        session.confirmRecipeName("solve-1-2to1")
        assertEquals(listOf(Recipe("solve-1-2to1", 1, listOf(Move(2, 1)), 2, 1)), session.state.recipes)
        assertEquals("Goal: move the disc from peg 2 to peg 1", session.state.goalText)
    }

    @Test
    fun decliningTheSaveOfferStartsTheNewGame() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        session.restartSameSize()
        assertEquals(DialogState.OfferSave(NewGame(2)), session.state.dialog)
        session.answerOfferSave(save = false)
        assertNull(session.state.dialog)
        assertTrue(session.state.history.isEmpty())
        assertTrue(session.state.recipes.isEmpty())
        assertTrue(session.state.tierTwoUnlocked)
    }

    @Test
    fun cancellingTheSaveOfferKeepsTheWonGame() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        session.restartSameSize()
        session.dismissDialog()
        assertEquals(3, session.state.history.size)
        assertTrue(session.state.boardSolved)
    }

    @Test
    fun noSaveOfferForAnUnwonOrAnAlreadySavedGame() {
        val unwon: GameSession = newSession(2)
        unwon.play(listOf(Move(1, 2)))
        unwon.restartSameSize()
        assertNull(unwon.state.dialog)
        assertTrue(unwon.state.history.isEmpty())

        val saved: GameSession = newSession(1)
        saved.play(solution(1))
        saved.dismissDialog()
        saved.requestSave()
        saved.confirmRecipeName("solve-1")
        saved.restartSameSize()
        assertNull(saved.state.dialog)
        assertTrue(saved.state.history.isEmpty())
    }

    @Test
    fun viewingARecipeUnderTheDefaultLabellingListsItsSteps() {
        val session: GameSession = sessionWithRecipe(2)
        session.viewRecipe("solve-1")
        assertEquals(
            Detail.Lines(DetailKind.VIEW_STEPS, "solve-1", listOf("1. 1 -> 3")),
            session.state.detail,
        )
        assertEquals(Pane.REBINDING, session.state.pane)
        assertTrue(session.state.history.isEmpty())
    }

    @Test
    fun applyingUnderTheDefaultLabellingShowsTheEngineLog() {
        val session: GameSession = sessionWithRecipe(1)
        session.applyRecipe("solve-1")
        val state: UiState = session.state
        val detail: Detail = state.detail
        assertTrue(detail is Detail.Lines && detail.kind == DetailKind.APPLY_LOG && detail.lines.last() == "Done.")
        assertEquals(Pane.REBINDING, state.pane)
        assertEquals(listOf(Move(1, 3)), state.history.map { it.move })
        assertTrue(state.boardSolved)
        assertTrue(state.dialog is DialogState.Win) // every win, a replayed one too
    }

    @Test
    fun aGameWonByReplayingARecipeIsNotOfferedForSaving() {
        val session: GameSession = sessionWithRecipe(1)
        session.applyRecipe("solve-1")
        session.dismissDialog()
        session.restartSameSize()
        assertNull(session.state.dialog)
        assertTrue(session.state.history.isEmpty())
    }

    @Test
    fun applyingUnderARelabellingShowsTheThreePanelRebinding() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.ONE_THREE_TWO)
        session.applyRecipe("solve-1")
        val state: UiState = session.state
        assertEquals(
            Detail.Rebinding(
                kind = DetailKind.APPLY_REBINDING,
                recipeName = "solve-1",
                leftHeader = "Recipe (its labels)",
                rows = listOf(RebindingRow(1, Move(1, 3), Move(1, 2))),
                bindings = listOf(Binding(1, 1), Binding(2, 3), Binding(3, 2)),
                selectedRow = null,
                stoppedMessage = null,
            ),
            state.detail,
        )
        assertEquals(Status.Applied("solve-1", 1), state.status)
        assertEquals(listOf(Move(1, 2)), state.history.map { it.move })
        assertEquals(Pane.REBINDING, state.pane)
    }

    @Test
    fun selectingARebindingRowMarksTheTwoBindingsItsMoveUses() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.ONE_THREE_TWO)
        session.applyRecipe("solve-1")
        assertEquals(emptySet<Int>(), (session.state.detail as Detail.Rebinding).markedLabels)
        session.selectRebindingRow(0)
        val selected: Detail.Rebinding = session.state.detail as Detail.Rebinding
        assertEquals(0, selected.selectedRow)
        assertEquals(setOf(1, 3), selected.markedLabels)
        session.selectRebindingRow(0)
        assertNull((session.state.detail as Detail.Rebinding).selectedRow)
        session.selectRebindingRow(7)
        assertNull((session.state.detail as Detail.Rebinding).selectedRow)
    }

    @Test
    fun viewingUnderARelabellingAgreesWithTheEngineRebindingOfAnApply() {
        Labelling.entries.filter { it != Labelling.ONE_TWO_THREE }.forEach { labelling: Labelling ->
            val engine: HanoiEngine = createEngine(2)
            val session: GameSession = GameSession(engine)
            session.play(solution(2))
            session.dismissDialog()
            session.requestSave()
            session.confirmRecipeName("solve-2")
            session.requestNewGame()
            session.chooseDiscCount(3)
            session.relabel(labelling)

            session.viewRecipe("solve-2")
            val viewed: Detail.Rebinding = session.state.detail as Detail.Rebinding
            assertEquals(DetailKind.VIEW_REBINDING, viewed.kind)
            assertTrue(session.state.history.isEmpty())

            val applied: ApplyResult.Applied = engine.applyRecipe("solve-2") as ApplyResult.Applied
            assertEquals(applied.rebinding?.bindings, viewed.bindings)
            assertEquals(applied.rebinding?.labelMoves, viewed.rows.map { it.labelMove })
            assertEquals(applied.rebinding?.reboundMoves, viewed.rows.map { it.reboundMove })
        }
    }

    @Test
    fun aMoveUnderARelabellingShowsItsRebinding() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.THREE_TWO_ONE)
        session.tapPeg(1)
        session.tapPeg(2)
        val detail: Detail.Rebinding = session.state.detail as Detail.Rebinding
        assertEquals(DetailKind.MOVE_REBINDING, detail.kind)
        assertEquals("Move (your labels)", detail.leftHeader)
        assertEquals(listOf(RebindingRow(1, Move(3, 2), Move(1, 2))), detail.rows)
        assertEquals(Status.Moved(3, 2), session.state.status)
        assertEquals(Pane.HISTORY, session.state.pane)
    }

    @Test
    fun relabellingClearsARebindingTableOfThePreviousLabelling() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.ONE_THREE_TWO)
        session.viewRecipe("solve-1")
        session.relabel(Labelling.TWO_ONE_THREE)
        assertEquals(Detail.None, session.state.detail)
    }

    @Test
    fun anApplyThatHitsAnIllegalStepStopsWithTheEngineReason() {
        val session: GameSession = sessionWithRecipe(2)
        session.play(listOf(Move(1, 3)))
        session.applyRecipe("solve-1")
        val status: Status = session.state.status
        assertTrue(status is Status.EngineMessage && status.isError && "larger on smaller" in status.text)
        assertEquals(1, session.state.history.size)
    }
}

class HistoryReviewTest {
    private fun sessionWithThreeMoves(): GameSession {
        val session: GameSession = newSession(3)
        session.play(solution(3).take(3))
        return session
    }

    @Test
    fun choosingAPastMoveShowsTheBoardAfterIt() {
        val session: GameSession = sessionWithThreeMoves()
        session.reviewMove(1)
        val state: UiState = session.state
        assertEquals(1, state.reviewCount)
        assertEquals(1, state.board.moveCount)
        assertEquals(listOf(3, 2), state.board.pegs[0].discs)
        assertNull(state.validMovesText)
        assertEquals(Status.Reviewing(1, 3), state.status)
        assertEquals(3, state.history.size)
    }

    @Test
    fun theLastMoveIsTheLiveGame() {
        val session: GameSession = sessionWithThreeMoves()
        session.reviewMove(1)
        session.reviewMove(3)
        assertNull(session.state.reviewCount)
        session.reviewMove(2)
        session.backToCurrent()
        assertNull(session.state.reviewCount)
        assertEquals(3, session.state.board.moveCount)
        assertEquals(Status.Idle, session.state.status)
    }

    @Test
    fun aMoveWhileReviewingAsksBeforeDroppingTheLaterMoves() {
        val session: GameSession = sessionWithThreeMoves()
        session.reviewMove(1)
        session.tapPeg(1)
        assertTrue(session.state.targetPegs.isEmpty())
        session.tapPeg(2)
        assertEquals(
            DialogState.ConfirmTruncate(1, 3, PendingAction.MoveDisc(1, 2)),
            session.state.dialog,
        )
        assertEquals(3, session.state.history.size)

        session.dismissDialog()
        assertEquals(1, session.state.reviewCount)
        assertEquals(3, session.state.history.size)

        session.tapPeg(1)
        session.tapPeg(2)
        session.confirmTruncate()
        val state: UiState = session.state
        assertNull(state.dialog)
        assertNull(state.reviewCount)
        assertEquals(listOf(Move(1, 3), Move(1, 2)), state.history.map { it.move })
    }

    @Test
    fun anEmptyPegOfTheReviewedBoardIsNotPicked() {
        val session: GameSession = sessionWithThreeMoves()
        session.reviewMove(1)
        session.tapPeg(2)
        assertNull(session.state.selectedPeg)
        assertEquals(Status.EmptyPegInReview(2), session.state.status)
        assertEquals(3, session.state.history.size)
    }

    @Test
    fun continuingFromBeforeTheWinUnwinsTheGame() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        session.reviewMove(1)
        assertFalse(session.state.canSave)
        assertFalse(session.state.boardSolved)
        session.tapPeg(2)
        session.tapPeg(1)
        session.confirmTruncate()
        val state: UiState = session.state
        assertEquals(2, state.history.size)
        assertFalse(state.canSave)
        assertTrue(state.tierTwoUnlocked)
        session.restartSameSize()
        assertNull(session.state.dialog)
    }

    @Test
    fun anApplyWhileReviewingAsksToo() {
        val session: GameSession = sessionWithRecipe(2)
        session.play(listOf(Move(1, 2), Move(2, 3)))
        session.reviewMove(1)
        session.applyRecipe("solve-1")
        assertEquals(
            DialogState.ConfirmTruncate(1, 2, PendingAction.ApplyRecipe("solve-1")),
            session.state.dialog,
        )
        session.confirmTruncate()
        assertEquals(listOf(Move(1, 2), Move(1, 3)), session.state.history.map { it.move })
    }

    @Test
    fun aNewGameLeavesReview() {
        val session: GameSession = sessionWithThreeMoves()
        session.reviewMove(2)
        session.restartSameSize()
        assertNull(session.state.reviewCount)
        assertTrue(session.state.history.isEmpty())
    }
}

class CompareTest {
    @Test
    fun compareOpensOnTheFirstTwoRecipesAndFollowsTheChoosers() {
        val session: GameSession = sessionWithRecipe(1)
        assertFalse(session.state.canCompare)
        session.openCompare()
        assertNull(session.state.dialog)

        session.requestNewGame()
        session.chooseDiscCount(1, startPeg = 2, goalPeg = 1)
        session.play(solution(1, from = 2, to = 1))
        session.dismissDialog()
        session.requestSave()
        session.confirmRecipeName("solve-1-2to1")
        assertTrue(session.state.canCompare)

        session.openCompare()
        val open: DialogState? = session.state.dialog
        assertTrue(open is DialogState.CompareRecipes)
        open as DialogState.CompareRecipes
        assertEquals(listOf("solve-1", "solve-1-2to1"), open.names)
        assertEquals("solve-1" to "solve-1-2to1", open.first to open.second)
        val compared: CompareResult = open.result
        assertTrue(compared is CompareResult.Compared && compared.differing == 0)

        session.chooseCompared("solve-1-2to1", "solve-1")
        val swapped: DialogState.CompareRecipes = session.state.dialog as DialogState.CompareRecipes
        assertEquals("solve-1-2to1" to "solve-1", swapped.first to swapped.second)
        assertEquals(
            "Comparing 'solve-1-2to1' (peg 2 to peg 1) with 'solve-1' (peg 1 to peg 3), 1 discs:",
            swapped.result.lines.first(),
        )
        session.dismissDialog()
        assertNull(session.state.dialog)
    }
}
