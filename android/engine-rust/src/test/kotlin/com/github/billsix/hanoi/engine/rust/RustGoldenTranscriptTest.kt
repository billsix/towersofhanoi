package com.github.billsix.hanoi.engine.rust

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.GoldenTranscriptContract

/** The Rust engine against the golden transcripts of the Python oracle; every line matches. */
class RustGoldenTranscriptTest : GoldenTranscriptContract() {
    override fun createEngine(discCount: Int): HanoiEngine = RustHanoiEngine(discCount = discCount)
}
