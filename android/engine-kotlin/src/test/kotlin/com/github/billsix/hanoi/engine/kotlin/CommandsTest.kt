package com.github.billsix.hanoi.engine.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The command grammar: ported from `python/tests/test_commands.py` and the `commands.py` doctests. */
class CommandsTest {
    @Test
    fun parseMove() {
        val cases: Map<String, MoveCmd> =
            mapOf(
                "1 3" to MoveCmd(1, 3),
                "2 1" to MoveCmd(2, 1),
                "  1   3  " to MoveCmd(1, 3),
                "13" to MoveCmd(1, 3),
                "31" to MoveCmd(3, 1),
                "1 -> 3" to MoveCmd(1, 3),
                "1->3" to MoveCmd(1, 3),
                "  1->3  " to MoveCmd(1, 3),
                "1 ->3" to MoveCmd(1, 3),
                "1-> 3" to MoveCmd(1, 3),
                "3 -> 1" to MoveCmd(3, 1),
            )
        for ((line: String, expected: MoveCmd) in cases) {
            assertEquals(expected, parse(line), line)
        }
    }

    @Test
    fun parseArrowMoveInvalid() {
        for (line: String in listOf("1 -> 1", "4 -> 1", "1 -> wat", "-> 3")) {
            assertIs<ParseError>(parse(line), line)
        }
    }

    @Test
    fun parseMoveInvalidReturnsParseError() {
        for (line: String in listOf("1 1", "11", "4 1", "1 4", "0 3", "44")) {
            assertIs<ParseError>(parse(line), line)
        }
    }

    @Test
    fun moveErrorMessages() {
        assertEquals(ParseError("move labels must be 1, 2, or 3 — got 4 and 1"), parse("4 1"))
        assertEquals(ParseError("can't move from peg 2 to itself"), parse("22"))
        assertEquals(
            ParseError("couldn't parse move '1 -> wat' — expected '<from> -> <to>', e.g. '1 -> 3'"),
            parse("1 -> wat"),
        )
        assertEquals(
            ParseError("move labels must be 1, 2, or 3 — got 99999999999999999999 and 1"),
            parse("99999999999999999999 1"),
        )
    }

    @Test
    fun parseRelabel() {
        val cases: Map<String, List<Int>> =
            mapOf(
                "relabel 1 2 3" to listOf(1, 2, 3),
                "relabel 2 1 3" to listOf(2, 1, 3),
                "relabel 3 2 1" to listOf(3, 2, 1),
                "RELABEL 1 3 2" to listOf(1, 3, 2),
            )
        for ((line: String, labels: List<Int>) in cases) {
            assertEquals(RelabelCmd(labels), parse(line), line)
        }
    }

    @Test
    fun parseRelabelInvalid() {
        val lines: List<String> =
            listOf(
                "relabel",
                "relabel 1 2",
                "relabel 1 2 3 4",
                "relabel 1 1 1",
                "relabel 1 2 4",
                "relabel a b c",
            )
        for (line: String in lines) {
            assertIs<ParseError>(parse(line), line)
        }
        assertEquals(
            ParseError("relabel needs a permutation of 1,2,3 — got (1, 1, 1)"),
            parse("relabel 1 1 1"),
        )
        assertEquals(
            ParseError("relabel takes three labels, e.g. 'relabel 2 1 3'"),
            parse("relabel a b c"),
        )
    }

    @Test
    fun parseHelpQuitEmptyListHistory() {
        for (line: String in listOf("help", "h", "?", "HELP")) {
            assertEquals(HelpCmd, parse(line), line)
        }
        for (line: String in listOf("quit", "q", "exit", "QUIT", "Q")) {
            assertEquals(QuitCmd, parse(line), line)
        }
        for (line: String in listOf("", "   ", "\t", "\n")) {
            assertEquals(EmptyCmd, parse(line))
        }
        assertEquals(ListCmd, parse("LIST"))
        for (line: String in listOf("history", "moves", "History")) {
            assertEquals(HistoryCmd, parse(line), line)
        }
    }

    @Test
    fun parseGarbageReturnsParseError() {
        val lines: List<String> = listOf("wat", "move 1 3", "1 2 3", "relabel-now 1 2 3", "saveapply foo")
        for (line: String in lines) {
            assertIs<ParseError>(parse(line), line)
        }
        assertEquals(
            ParseError("unrecognised command: 'wat'. Type 'help' for the command list."),
            parse("  wat "),
        )
    }

    @Test
    fun parseNamedCommands() {
        assertEquals(SaveCmd("my 3-disc solve"), parse("save my 3-disc solve"))
        assertEquals(ApplyCmd("foo"), parse("apply foo"))
        assertEquals(ShowCmd("foo"), parse("show foo"))
        assertEquals(SaveCmd("Two Words"), parse("SAVE Two   Words"))
        assertEquals(
            ParseError("save needs a recipe name, e.g. 'save my-3-disc-solve'"),
            parse("save"),
        )
        assertEquals(
            ParseError("apply needs a recipe name, e.g. 'apply my-3-disc-solve'"),
            parse("apply"),
        )
        assertEquals(
            ParseError("show needs a recipe name, e.g. 'show my-3-disc-solve'"),
            parse("show"),
        )
    }

    @Test
    fun pythonReprQuoting() {
        assertEquals("'plain'", pythonRepr("plain"))
        assertEquals("\"it's\"", pythonRepr("it's"))
        assertEquals("'say \"hi\"'", pythonRepr("say \"hi\""))
        assertEquals("'say \"hi\" it\\'s'", pythonRepr("say \"hi\" it's"))
        assertEquals("'a\\\\b\\tc'", pythonRepr("a\\b\tc"))
    }

    @Test
    fun completionsVerbsAtLineStart() {
        assertEquals(COMMAND_VERBS.toSet(), completions("", "", NAMES).toSet())
        assertEquals(listOf("apply"), completions("ap", "ap", NAMES))
        assertEquals(listOf("save", "show"), completions("s", "s", NAMES))
    }

    @Test
    fun completionsRecipeNamesAfterApplyAndShow() {
        assertEquals(listOf("other", "solve-2"), completions("apply ", "", NAMES))
        assertEquals(listOf("solve-2"), completions("apply so", "so", NAMES))
        assertEquals(listOf("other"), completions("show ot", "ot", NAMES))
    }

    @Test
    fun completionsNoneAfterSaveOrOtherVerbs() {
        assertEquals(emptyList(), completions("save so", "so", NAMES))
        assertEquals(emptyList(), completions("save ", "", NAMES))
        assertEquals(emptyList(), completions("list ", "", NAMES))
    }

    private companion object {
        val NAMES: List<String> = listOf("other", "solve-2")
    }
}
