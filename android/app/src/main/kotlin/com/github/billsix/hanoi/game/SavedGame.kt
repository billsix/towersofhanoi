package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.Move
import com.github.billsix.hanoi.engine.MoveResult
import com.github.billsix.hanoi.engine.Recipe

/**
 * What survives the end of the process. An engine keeps its state in memory only, so a
 * session is rebuilt by replaying this into a fresh engine ([restoreSession]).
 *
 * @property discCount the disc count of the current game.
 * @property startPeg the peg number the current game's discs started on.
 * @property goalPeg the peg number the current game is won on.
 * @property labelling the current labelling.
 * @property moves the moves of the current game in physical peg numbers.
 * @property recipes the saved recipes.
 * @property hasWon whether a game was won in the session, which unlocks relabel and recipes.
 * @property reviewCount how many moves the board showed while reviewing, or `null`.
 * @property solutionSaved whether the won game on the board was saved as a recipe.
 * @property wonViaApply whether the won game on the board was won by replaying a recipe.
 * @property pane the pane a phone showed.
 */
data class SavedGame(
    val discCount: Int,
    val labelling: Labelling,
    val moves: List<Move>,
    val recipes: List<Recipe>,
    val hasWon: Boolean,
    val reviewCount: Int?,
    val solutionSaved: Boolean,
    val wonViaApply: Boolean,
    val pane: Pane,
    val startPeg: Int = 1,
    val goalPeg: Int = 3,
) {
    /**
     * This saved game as text, one field per line; [decode] reads it back. A recipe name
     * may hold any character.
     */
    fun encode(): String {
        val fields: List<String> =
            listOf(
                HEADER,
                "discs $discCount",
                "pegs $startPeg $goalPeg",
                "labelling ${labelling.name}",
                "won ${flag(hasWon)}",
                "review ${reviewCount ?: NO_REVIEW}",
                "saved ${flag(solutionSaved)}",
                "viaApply ${flag(wonViaApply)}",
                "pane ${pane.name}",
                "moves ${encodeMoves(moves)}",
            )
        val recipeLines: List<String> =
            recipes.map { recipe: Recipe ->
                "recipe ${recipe.discCount}@${recipe.startPeg}${recipe.goalPeg} " +
                    "${encodeMoves(recipe.moves)} ${escape(recipe.name)}"
            }
        return (fields + recipeLines).joinToString("\n")
    }

    /** The text format of a saved game. */
    companion object {
        private const val HEADER: String = "hanoi-saved-game 1"
        private const val NO_REVIEW: Int = -1
        private const val NO_MOVES: String = "-"

        /** The saved game [text] holds, or `null` when [text] is not one. */
        fun decode(text: String): SavedGame? {
            val lines: List<String> = text.split("\n")
            if (lines.firstOrNull() != HEADER) {
                return null
            }
            val fields: Map<String, String> =
                lines.drop(1)
                    .filterNot { it.startsWith("recipe ") }
                    .associate { line: String -> line.substringBefore(" ") to line.substringAfter(" ", "") }
            val recipes: List<Recipe> =
                lines.filter { it.startsWith("recipe ") }.map { line: String ->
                    decodeRecipe(line) ?: return null
                }
            // A save from before the start/goal choice has no "pegs" line: peg 1 to peg 3.
            val pegs: List<Int> =
                fields["pegs"]
                    ?.split(" ")
                    ?.mapNotNull(String::toIntOrNull)
                    ?.takeIf { it.size == 2 && it.all { peg: Int -> peg in 1..3 } && it[0] != it[1] }
                    ?: listOf(1, 3)
            return SavedGame(
                discCount = fields["discs"]?.toIntOrNull() ?: return null,
                labelling =
                    Labelling.entries.firstOrNull { it.name == fields["labelling"] } ?: return null,
                moves = decodeMoves(fields["moves"] ?: return null) ?: return null,
                recipes = recipes,
                hasWon = fields["won"] == flag(true),
                reviewCount = fields["review"]?.toIntOrNull()?.takeIf { it != NO_REVIEW },
                solutionSaved = fields["saved"] == flag(true),
                wonViaApply = fields["viaApply"] == flag(true),
                pane = Pane.entries.firstOrNull { it.name == fields["pane"] } ?: Pane.HISTORY,
                startPeg = pegs[0],
                goalPeg = pegs[1],
            )
        }

        private fun flag(value: Boolean): String = if (value) "1" else "0"

        /** Moves as two digits each, from then to, joined by commas; `-` for none. */
        private fun encodeMoves(moves: List<Move>): String =
            if (moves.isEmpty()) NO_MOVES else moves.joinToString(",") { "${it.from}${it.to}" }

        private fun decodeMoves(text: String): List<Move>? {
            if (text == NO_MOVES) {
                return emptyList()
            }
            return text.split(",").map { pair: String ->
                val from: Int = pair.getOrNull(0)?.digitToIntOrNull() ?: return null
                val to: Int = pair.getOrNull(1)?.digitToIntOrNull() ?: return null
                if (pair.length != 2) {
                    return null
                }
                Move(from, to)
            }
        }

        private fun decodeRecipe(line: String): Recipe? {
            val parts: List<String> = line.split(" ", limit = 4)
            if (parts.size != 4) {
                return null
            }
            // `<discs>@<start><goal>`; a save from before recipes kept their pegs has only
            // `<discs>`: peg 1 to peg 3.
            val pegs: String = parts[1].substringAfter("@", "13")
            val startPeg: Int = pegs.getOrNull(0)?.digitToIntOrNull() ?: return null
            val goalPeg: Int = pegs.getOrNull(1)?.digitToIntOrNull() ?: return null
            if (pegs.length != 2 || startPeg !in 1..3 || goalPeg !in 1..3 || startPeg == goalPeg) {
                return null
            }
            return Recipe(
                name = unescape(parts[3]),
                discCount = parts[1].substringBefore("@").toIntOrNull() ?: return null,
                moves = decodeMoves(parts[2]) ?: return null,
                startPeg = startPeg,
                goalPeg = goalPeg,
            )
        }

        /** [name] on one line: a backslash doubled, a line break written as `\n`. */
        private fun escape(name: String): String =
            name.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")

        private fun unescape(text: String): String {
            val result: StringBuilder = StringBuilder()
            var index: Int = 0
            while (index < text.length) {
                val char: Char = text[index]
                val next: Char? = text.getOrNull(index + 1)
                if (char == BACKSLASH && next != null) {
                    result.append(
                        when (next) {
                            LETTER_N -> NEWLINE
                            LETTER_R -> CARRIAGE_RETURN
                            else -> next
                        },
                    )
                    index += 2
                } else {
                    result.append(char)
                    index += 1
                }
            }
            return result.toString()
        }

        private const val BACKSLASH: Char = '\\'
        private const val LETTER_N: Char = 'n'
        private const val LETTER_R: Char = 'r'
        private const val NEWLINE: Char = '\n'
        private const val CARRIAGE_RETURN: Char = '\r'
    }
}

/**
 * Rebuilds a session from [saved] in a fresh engine made by [engineFactory].
 *
 * Each recipe is replayed in a game of its own disc count and pegs and saved under its name; a past
 * win is made known to the engine by winning a one-disc game when no recipe replay did; then
 * the current game is replayed and the labelling set. A recipe or a game whose moves the
 * engine refuses is replayed up to the refused move.
 */
fun restoreSession(saved: SavedGame, engineFactory: (Int) -> HanoiEngine): GameSession {
    val discRange: IntRange = GameSession.MIN_DISC_COUNT..GameSession.MAX_DISC_COUNT
    val discCount: Int = saved.discCount.coerceIn(discRange)
    val engine: HanoiEngine = engineFactory(discCount)
    saved.recipes.filter { it.discCount in discRange }.forEach { recipe: Recipe ->
        engine.newGame(recipe.discCount, recipe.startPeg, recipe.goalPeg)
        if (replay(engine, recipe.moves)) {
            engine.saveRecipe(recipe.name)
        }
    }
    if (saved.hasWon && !engine.hasWonThisSession) {
        engine.newGame(1)
        engine.move(1, 3)
    }
    engine.newGame(discCount, saved.startPeg, saved.goalPeg)
    replay(engine, saved.moves)
    engine.relabel(saved.labelling)
    val session: GameSession = GameSession(engine)
    session.adopt(saved)
    return session
}

/**
 * Makes [moves], given in physical peg numbers, on the current game of [engine], which
 * wears the default labelling. Stops at the first refused move.
 *
 * @return whether every move was made.
 */
private fun replay(engine: HanoiEngine, moves: List<Move>): Boolean =
    moves.all { move: Move ->
        when (engine.move(move.from, move.to)) {
            is MoveResult.Moved -> true
            is MoveResult.Rejected -> false
        }
    }
