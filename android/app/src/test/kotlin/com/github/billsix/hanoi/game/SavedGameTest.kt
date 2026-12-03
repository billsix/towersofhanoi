package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.HanoiViewModel
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.Recipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [session] saved as text, read back and replayed into a fresh engine. */
private fun roundTrip(session: GameSession): GameSession {
    val decoded: SavedGame? = SavedGame.decode(session.snapshot().encode())
    assertEquals(session.snapshot(), decoded)
    return restoreSession(checkNotNull(decoded), ::createEngine)
}

class SavedGameCodecTest {
    @Test
    fun aSavedGameReadsBackEqual() {
        val saved: SavedGame =
            SavedGame(
                discCount = 4,
                labelling = Labelling.THREE_ONE_TWO,
                moves = listOf(Move(1, 2), Move(1, 3), Move(2, 3)),
                recipes =
                    listOf(
                        Recipe("solve-1", 1, listOf(Move(1, 3))),
                        Recipe("two words, a \\ and\na line break", 2, solution(2)),
                        Recipe("recipe 3 13 x", 1, emptyList()),
                        Recipe("from the centre", 1, listOf(Move(2, 1)), 2, 1),
                    ),
                hasWon = true,
                reviewCount = 2,
                solutionSaved = true,
                wonViaApply = false,
                pane = Pane.RECIPES,
                startPeg = 2,
                goalPeg = 1,
            )
        assertEquals(saved, SavedGame.decode(saved.encode()))
    }

    @Test
    fun anEmptyGameReadsBackEqual() {
        val saved: SavedGame = newSession(3).snapshot()
        assertEquals(emptyList<Move>(), saved.moves)
        assertNull(saved.reviewCount)
        assertEquals(saved, SavedGame.decode(saved.encode()))
    }

    @Test
    fun textThatIsNotASavedGameIsRefused() {
        assertNull(SavedGame.decode(""))
        assertNull(SavedGame.decode("something else"))
        assertNull(SavedGame.decode("hanoi-saved-game 1\ndiscs three"))
        val saved: String = newSession(3).snapshot().encode()
        assertNull(SavedGame.decode(saved.replace("moves -", "moves 1x")))
        assertNull(SavedGame.decode(saved.replace("ONE_TWO_THREE", "NO_SUCH")))
    }
}

class RestoreByReplayTest {
    @Test
    fun aGameInProgressComesBackWithItsLabellingRecipesAndReview() {
        val session: GameSession = sessionWithRecipe(3)
        session.play(solution(3).take(4))
        session.relabel(Labelling.TWO_THREE_ONE)
        session.selectPane(Pane.RECIPES)
        session.reviewMove(2)

        val restored: UiState = roundTrip(session).state
        assertEquals(session.state.copy(detail = Detail.None), restored)
        assertEquals(2, restored.reviewCount)
        assertEquals(Labelling.TWO_THREE_ONE, restored.labelling)
        assertEquals(listOf("solve-1"), restored.recipes.map { it.name })
        assertEquals(4, restored.history.size)
        assertEquals(Pane.RECIPES, restored.pane)
    }

    @Test
    fun aPastWinStaysKnownWithoutAnyRecipe() {
        val session: GameSession = newSession(1)
        session.play(solution(1))
        session.dismissDialog()
        session.restartSameSize()
        session.answerOfferSave(save = false)

        val restored: GameSession = roundTrip(session)
        assertTrue(restored.state.tierTwoUnlocked)
        assertTrue(restored.state.recipes.isEmpty())
        assertTrue(restored.state.history.isEmpty())
        restored.play(solution(1))
        val dialog: DialogState? = restored.state.dialog
        assertTrue(dialog is DialogState.Win && dialog.lines.size == 2) // no re-teaching
        assertTrue(restored.state.status is Status.EngineMessage)
    }

    @Test
    fun aSessionWithoutAWinComesBackLocked() {
        val session: GameSession = newSession(2)
        session.play(listOf(Move(1, 2)))
        val restored: GameSession = roundTrip(session)
        assertFalse(restored.state.tierTwoUnlocked)
        restored.play(listOf(Move(1, 3), Move(2, 3)))
        assertTrue(restored.state.dialog is DialogState.Win)
    }

    @Test
    fun aWonUnsavedGameStillOffersTheSaveAfterRestore() {
        val session: GameSession = newSession(2)
        session.play(solution(2))
        session.dismissDialog()
        val restored: GameSession = roundTrip(session)
        assertTrue(restored.state.canSave)
        assertTrue(restored.state.boardSolved)
        restored.restartSameSize()
        assertEquals(DialogState.OfferSave(NewGame(2)), restored.state.dialog)
    }

    @Test
    fun aGameWonByReplayingARecipeStaysExemptFromTheSaveOffer() {
        val session: GameSession = sessionWithRecipe(1)
        session.applyRecipe("solve-1")
        val restored: GameSession = roundTrip(session)
        restored.restartSameSize()
        assertNull(restored.state.dialog)
    }

    @Test
    fun aRecipeOfAnotherDiscCountIsRestoredAndStillApplies() {
        val session: GameSession = sessionWithRecipe(2)
        session.relabel(Labelling.ONE_THREE_TWO)
        val restored: GameSession = roundTrip(session)
        assertEquals(listOf(Recipe("solve-1", 1, listOf(Move(1, 3)))), restored.state.recipes)
        restored.applyRecipe("solve-1")
        assertEquals(listOf(Move(1, 2)), restored.state.history.map { it.move })
    }

    @Test
    fun savedMovesTheEngineRefusesAreReplayedUpToTheRefusedOne() {
        val saved: SavedGame =
            newSession(2).snapshot().copy(moves = listOf(Move(1, 2), Move(1, 2), Move(1, 3)), reviewCount = 9)
        val restored: UiState = restoreSession(saved, ::createEngine).state
        assertEquals(listOf(Move(1, 2)), restored.history.map { it.move })
        assertNull(restored.reviewCount)
    }
}

class HanoiViewModelTest {
    @Test
    fun aColdStartMakesANewThreeDiscGameOnce() {
        val viewModel: HanoiViewModel = HanoiViewModel()
        assertTrue(viewModel.start(null))
        assertEquals(3, viewModel.session.state.discCount)
        viewModel.session.tapPeg(1)
        assertFalse(viewModel.start(null))
        assertEquals(1, viewModel.session.state.selectedPeg)
    }

    @Test
    fun aNewViewModelRebuildsTheGameFromTheSavedText() {
        val first: HanoiViewModel = HanoiViewModel()
        first.start(null)
        first.session.play(listOf(Move(1, 3), Move(1, 2)))
        val text: String = first.savedText()

        val second: HanoiViewModel = HanoiViewModel()
        assertFalse(second.start(text))
        assertEquals(first.session.state, second.session.state.copy(status = first.session.state.status))
    }

    @Test
    fun unreadableSavedTextStartsANewGame() {
        val viewModel: HanoiViewModel = HanoiViewModel()
        assertTrue(viewModel.start("not a saved game"))
        assertTrue(viewModel.session.state.history.isEmpty())
    }
}
