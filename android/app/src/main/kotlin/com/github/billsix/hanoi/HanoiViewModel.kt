package com.github.billsix.hanoi

import androidx.lifecycle.ViewModel
import com.github.billsix.hanoi.game.GameSession
import com.github.billsix.hanoi.game.SavedGame
import com.github.billsix.hanoi.game.createEngine
import com.github.billsix.hanoi.game.restoreSession

/**
 * Keeps the [GameSession] across configuration changes (a rotation, a switch between the
 * phone and the tablet layout), so the whole game, the open dialog and the picked peg
 * outlive the activity that shows them.
 *
 * The end of the process is survived another way: the activity saves [savedText] in its
 * instance state and hands it back to [start], which replays it into a fresh engine.
 */
class HanoiViewModel : ViewModel() {
    private var current: GameSession? = null

    /** The session on screen; a new three-disc game when [start] has not made one. */
    val session: GameSession
        get() = current ?: GameSession(createEngine(GameSession.DEFAULT_DISC_COUNT)).also { current = it }

    /**
     * Makes the session when there is none yet: rebuilt from [savedText] when that holds a
     * saved game, otherwise a new game. With a session already alive it does nothing.
     *
     * @param savedText what [savedText] returned before the process ended, or `null`.
     * @return whether a brand new game was started, which is when the app opens cold.
     */
    fun start(savedText: String?): Boolean {
        if (current != null) {
            return false
        }
        val saved: SavedGame? = savedText?.let(SavedGame::decode)
        if (saved == null) {
            current = GameSession(createEngine(GameSession.DEFAULT_DISC_COUNT))
            return true
        }
        current = restoreSession(saved, ::createEngine)
        return false
    }

    /** The session as text for the activity's saved instance state. */
    fun savedText(): String = session.snapshot().encode()
}
