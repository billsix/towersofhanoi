package com.github.billsix.hanoi.engine.rust

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.GoldenTranscriptContract

/**
 * The Rust engine against the golden transcripts of the Python oracle.
 *
 * Six of the seven transcripts replay exactly. In `illegal-moves`, the Rust crate words
 * eighteen error lines of the text command grammar differently from the oracle; they are
 * listed in [knownDivergences] with what the crate says, so the test fails when the crate
 * changes in either direction. The differences are in `rust/hanoigame/src/commands.rs` and
 * `engine.rs`:
 *
 * - Text the player typed is quoted with Rust's `{:?}` (always double quotes) where Python
 *   writes `repr` (single quotes, or double when the text holds a single quote).
 * - A recipe name is quoted with plain single quotes, not `repr`.
 * - The labels of a refused `relabel` are printed as a Rust array, `[1, 1, 1]`, not as a
 *   Python tuple, `(1, 1, 1)`.
 * - A move or relabel number too large for a `u32` makes the crate's parser panic; the
 *   wrapper crate catches that and answers with a line of its own.
 */
class RustGoldenTranscriptTest : GoldenTranscriptContract() {
    override fun createEngine(discCount: Int): HanoiEngine = RustHanoiEngine(discCount = discCount)

    override val knownDivergences: Map<String, Divergence>
        get() = TOO_LARGE + UNPARSED_MOVES + UNRECOGNISED + RELABEL_LABELS + RECIPE_NAMES

    private companion object {
        fun tooLarge(typed: String): String = "couldn't read \"$typed\" — a number in it is too large"

        /** A number that does not fit a `u32`. */
        val TOO_LARGE: Map<String, Divergence> =
            mapOf(
                "illegal-moves:180" to
                    Divergence(
                        "move labels must be 1, 2, or 3 — got 99999999999999999999 and 1",
                        tooLarge("99999999999999999999 -> 1"),
                    ),
                "illegal-moves:446" to
                    Divergence(
                        "relabel needs a permutation of 1,2,3 — got (3, 2, 99999999999999999999)",
                        tooLarge("relabel 03 02 99999999999999999999"),
                    ),
            )

        fun unparsedMove(quoted: String): String =
            "couldn't parse move $quoted — expected '<from> -> <to>', e.g. '1 -> 3'"

        /** An arrow with something other than two numbers around it. */
        val UNPARSED_MOVES: Map<String, Divergence> =
            mapOf(
                "illegal-moves:208" to Divergence(unparsedMove("'1 -> wat'"), unparsedMove("\"1 -> wat\"")),
                "illegal-moves:222" to Divergence(unparsedMove("'-> 3'"), unparsedMove("\"-> 3\"")),
                "illegal-moves:236" to Divergence(unparsedMove("'save a->b'"), unparsedMove("\"save a->b\"")),
            )

        fun unrecognised(quoted: String): String =
            "unrecognised command: $quoted. Type 'help' for the command list."

        /** A line that is no command. Left: Python's `repr`; right: Rust's `{:?}`. */
        val UNRECOGNISED: Map<String, Divergence> =
            mapOf(
                "illegal-moves:250" to Divergence(unrecognised("'wat'"), unrecognised("\"wat\"")),
                "illegal-moves:264" to Divergence(unrecognised("'move 1 3'"), unrecognised("\"move 1 3\"")),
                "illegal-moves:278" to Divergence(unrecognised("'1 2 3'"), unrecognised("\"1 2 3\"")),
                "illegal-moves:292" to Divergence(unrecognised("'123'"), unrecognised("\"123\"")),
                "illegal-moves:320" to
                    Divergence(unrecognised("'say \"hi\"'"), unrecognised("\"say \\\"hi\\\"\"")),
                "illegal-moves:334" to
                    Divergence(unrecognised("'say \"hi\" it\\'s'"), unrecognised("\"say \\\"hi\\\" it's\"")),
                "illegal-moves:348" to
                    Divergence(unrecognised("'back\\\\slash'"), unrecognised("\"back\\\\slash\"")),
                "illegal-moves:362" to Divergence(unrecognised("'tab\\there'"), unrecognised("\"tab\\there\"")),
                "illegal-moves:474" to
                    Divergence(unrecognised("'relabel-now 1 2 3'"), unrecognised("\"relabel-now 1 2 3\"")),
                "illegal-moves:614" to Divergence(unrecognised("'list extra'"), unrecognised("\"list extra\"")),
            )

        fun notAPermutation(labels: String): String = "relabel needs a permutation of 1,2,3 — got $labels"

        /** Three labels that are not 1, 2, 3 in some order. */
        val RELABEL_LABELS: Map<String, Divergence> =
            mapOf(
                "illegal-moves:418" to Divergence(notAPermutation("(1, 1, 1)"), notAPermutation("[1, 1, 1]")),
                "illegal-moves:432" to Divergence(notAPermutation("(1, 2, 4)"), notAPermutation("[1, 2, 4]")),
            )

        fun noRecipe(quoted: String): String = "No recipe named $quoted. Try 'list' to see saved recipes."

        /** A recipe name holding a single quote. */
        val RECIPE_NAMES: Map<String, Divergence> =
            mapOf("illegal-moves:558" to Divergence(noRecipe("\"it's\""), noRecipe("'it's'")))
    }
}
