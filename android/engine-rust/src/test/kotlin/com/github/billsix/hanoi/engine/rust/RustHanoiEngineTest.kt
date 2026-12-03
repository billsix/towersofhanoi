package com.github.billsix.hanoi.engine.rust

import com.github.billsix.hanoi.engine.CommandResult
import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.HanoiEngineContract
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Rust engine against the cases every engine must pass. The library under test is the
 * wrapper crate built for the build machine, loaded through JNA's desktop jar.
 */
class RustHanoiEngineTest : HanoiEngineContract() {
    override fun createEngine(discCount: Int): HanoiEngine = RustHanoiEngine(discCount = discCount)

    /**
     * The contract's case with one line worded as the Rust crate words it: `hanoigame` quotes
     * the unrecognised text with double quotes, where the Python oracle writes its `repr`
     * (single quotes). [RustGoldenTranscriptTest] lists every such difference.
     */
    @Test
    override fun helpParseErrorQuitAndEmpty() {
        val engine: HanoiEngine = createEngine(discCount = 3)
        val help: List<String> = drive(engine, listOf("help"))
        assertEquals("Commands:", help.first())
        assertEquals(12, help.size)
        assertTrue(help.any { line: String -> "relabel" in line })
        assertEquals(
            listOf("unrecognised command: \"wat\". Type 'help' for the command list."),
            drive(engine, listOf("wat")),
        )
        assertEquals(CommandResult(emptyList(), emptyList(), quit = true), engine.runCommand("quit"))
        assertEquals(CommandResult(emptyList(), emptyList(), quit = false), engine.runCommand(""))
    }
}
