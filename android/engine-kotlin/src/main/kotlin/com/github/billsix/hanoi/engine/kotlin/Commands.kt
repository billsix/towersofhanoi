package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.MoveRejection
import java.math.BigInteger

/** One parsed line of input. [parse] produces these; `GameSession.dispatch` runs them. */
internal sealed interface Command

/** Move the top disc from the peg labelled [fromLabel] to the peg labelled [toLabel]. */
internal data class MoveCmd(val fromLabel: Int, val toLabel: Int) : Command

/** Set the labelling so that physical pegs 1, 2, 3 wear [labels]. */
internal data class RelabelCmd(val labels: List<Int>) : Command

/** Save the just-won game's moves as the recipe [name]. */
internal data class SaveCmd(val name: String) : Command

/** Replay the recipe [name] through the current labelling. */
internal data class ApplyCmd(val name: String) : Command

/** Print the moves of the recipe [name]. */
internal data class ShowCmd(val name: String) : Command

/**
 * Set two saved recipes side by side. [names] holds every word after `compare`; the session
 * splits it into two saved names, since a name may hold spaces.
 */
internal data class CompareCmd(val names: String) : Command

/** List the saved recipes. */
internal data object ListCmd : Command

/** Show the running move history. */
internal data object HistoryCmd : Command

/** Show the help text. */
internal data object HelpCmd : Command

/** Leave the game. */
internal data object QuitCmd : Command

/** Blank input: nothing to do. */
internal data object EmptyCmd : Command

/** Input that is not a command; [message] says why. */
internal data class ParseError(val message: String) : Command

/** The keyword commands, in help order; the source of verb completion. */
internal val COMMAND_VERBS: List<String> =
    listOf("relabel", "save", "apply", "show", "compare", "list", "history", "help", "quit")

/** The command reference the `help` command prints. */
internal const val HELP_TEXT: String =
    "Commands:\n" +
        "  <from> -> <to>   move a disc, e.g. '1 -> 3' (also accepts '1 3' or '13')\n" +
        "  relabel a b c    rename pegs so physical pegs 1,2,3 show as a,b,c\n" +
        "                   (a,b,c must be a permutation of 1,2,3)\n" +
        "  save <name>      save the just-won solution as a recipe\n" +
        "  apply <name>     replay a saved recipe under the current labelling\n" +
        "  show <name>      print the moves in a saved recipe\n" +
        "  compare <a> <b>  set two saved recipes side by side, with the peg renaming\n" +
        "  list             list saved recipes\n" +
        "  history          show the running move list this game (also: 'moves')\n" +
        "  help             show this help\n" +
        "  quit             quit the game"

/**
 * A string written as Python's `repr` writes it, which is how the oracle quotes user text in
 * its messages: single quotes, or double quotes when the text holds a single quote and no
 * double quote; backslash escapes for the quote character, the backslash, and control
 * characters.
 */
internal fun pythonRepr(text: String): String {
    val quote: Char = if ('\'' in text && '"' !in text) '"' else '\''
    val body: String =
        text.asIterable().joinToString("") { char: Char ->
            when {
                char == quote || char == '\\' -> "\\$char"
                char == '\n' -> "\\n"
                char == '\r' -> "\\r"
                char == '\t' -> "\\t"
                char < ' ' || char == '\u007f' -> "\\x%02x".format(char.code)
                else -> char.toString()
            }
        }
    return "$quote$body$quote"
}

/** The number of Unicode code points in the string, which is what the oracle's `len` counts. */
internal fun String.codePointLength(): Int = codePointCount(0, length)

/** The string padded with spaces on the right to [width] code points. */
internal fun String.leftJustified(width: Int): String =
    this + " ".repeat(maxOf(0, width - codePointLength()))

/** Whether the string is one or more ASCII digits. */
private fun String.isDigits(): Boolean = isNotEmpty() && all { char: Char -> char in '0'..'9' }

/** The string split on runs of whitespace, with no empty parts. */
internal fun String.words(): List<String> =
    map { char: Char -> if (char.isWhitespace()) ' ' else char }
        .joinToString("")
        .split(' ')
        .filter { word: String -> word.isNotEmpty() }

/**
 * What is wrong with a pair of move labels, if anything.
 *
 * @property reason which check failed.
 * @property message the sentence for the player.
 */
internal data class MoveLabelProblem(val reason: MoveRejection, val message: String)

/**
 * Checks that [from] and [to] are both in 1..3 and differ.
 *
 * @return the problem, or `null` when the pair names a move.
 */
internal fun moveLabelProblem(from: BigInteger, to: BigInteger): MoveLabelProblem? {
    val range: ClosedRange<BigInteger> = BigInteger.ONE..BigInteger.valueOf(3)
    return when {
        from !in range || to !in range ->
            MoveLabelProblem(
                MoveRejection.LABEL_OUT_OF_RANGE,
                "move labels must be 1, 2, or 3 — got $from and $to",
            )
        from == to ->
            MoveLabelProblem(MoveRejection.SAME_PEG, "can't move from peg $from to itself")
        else -> null
    }
}

/** A [MoveCmd] for the digit strings [from] and [to], or the [ParseError] that refuses them. */
private fun moveOrError(from: String, to: String): Command {
    val fromLabel: BigInteger = BigInteger(from)
    val toLabel: BigInteger = BigInteger(to)
    val problem: MoveLabelProblem? = moveLabelProblem(fromLabel, toLabel)
    return if (problem != null) {
        ParseError(problem.message)
    } else {
        MoveCmd(fromLabel.toInt(), toLabel.toInt())
    }
}

/** Parses the arguments of `relabel`: [parts] is the whole line split into words. */
private fun parseRelabel(parts: List<String>): Command {
    val arguments: List<String> = parts.drop(1)
    if (arguments.size != 3 || !arguments.all { word: String -> word.isDigits() }) {
        return ParseError("relabel takes three labels, e.g. 'relabel 2 1 3'")
    }
    val labels: List<BigInteger> = arguments.map { word: String -> BigInteger(word) }
    if (labels.sorted() != listOf(1L, 2L, 3L).map(BigInteger::valueOf)) {
        return ParseError(
            "relabel needs a permutation of 1,2,3 — got (${labels.joinToString(", ")})",
        )
    }
    return RelabelCmd(labels.map { label: BigInteger -> label.toInt() })
}

/** Parses a keyword that takes a recipe name; [build] wraps the name. */
private fun parseNamed(verb: String, parts: List<String>, build: (String) -> Command): Command =
    if (parts.size < 2) {
        ParseError("$verb needs a recipe name, e.g. '$verb my-3-disc-solve'")
    } else {
        build(parts.drop(1).joinToString(" "))
    }

/**
 * Parses one line of input. Never throws.
 *
 * Accepted: `quit`/`q`/`exit`, `help`/`h`/`?`, `list`, `history`/`moves` (any case); a move
 * as `1 -> 3` (any spacing), `1 3` or `13`; `relabel a b c`; `save|apply|show <name>`;
 * `compare <a> <b>`. Anything else is a [ParseError].
 */
internal fun parse(line: String): Command {
    val text: String = line.trim()
    if (text.isEmpty()) {
        return EmptyCmd
    }
    when (text.lowercase()) {
        "quit", "q", "exit" -> return QuitCmd
        "help", "h", "?" -> return HelpCmd
        "list" -> return ListCmd
        "history", "moves" -> return HistoryCmd
        else -> Unit // not a bare keyword: a move or a keyword with arguments
    }
    if ("->" in text) {
        val from: String = text.substringBefore("->").trim()
        val to: String = text.substringAfter("->").trim()
        return if (from.isDigits() && to.isDigits()) {
            moveOrError(from, to)
        } else {
            ParseError(
                "couldn't parse move ${pythonRepr(text)} — expected '<from> -> <to>', " +
                    "e.g. '1 -> 3'",
            )
        }
    }
    if (text.isDigits() && text.length == 2) {
        return moveOrError(text.substring(0, 1), text.substring(1))
    }
    val parts: List<String> = text.words()
    if (parts.size == 2 && parts[0].isDigits() && parts[1].isDigits()) {
        return moveOrError(parts[0], parts[1])
    }
    return when (parts[0].lowercase()) {
        "relabel" -> parseRelabel(parts)
        "save" -> parseNamed("save", parts, ::SaveCmd)
        "apply" -> parseNamed("apply", parts, ::ApplyCmd)
        "show" -> parseNamed("show", parts, ::ShowCmd)
        "compare" ->
            if (parts.size < 3) {
                ParseError(
                    "compare needs two recipe names, e.g. 'compare solve-3-1to3 solve-3-2to1'",
                )
            } else {
                CompareCmd(parts.drop(1).joinToString(" "))
            }
        else ->
            ParseError(
                "unrecognised command: ${pythonRepr(text)}. Type 'help' for the command list.",
            )
    }
}

/**
 * Tab-completion candidates for the word [text], given the whole line [buffer]: command verbs
 * while on the first word, the recipe [names] after `apply `, `show ` or `compare `, and
 * nothing after any other verb (so `save ` never suggests overwriting a recipe).
 */
internal fun completions(buffer: String, text: String, names: List<String>): List<String> {
    val line: String = buffer.trimStart()
    return when {
        line.startsWith("apply ") || line.startsWith("show ") || line.startsWith("compare ") ->
            names.filter { name: String -> name.startsWith(text) }
        ' ' in line -> emptyList()
        else -> COMMAND_VERBS.filter { verb: String -> verb.startsWith(text) }
    }
}
