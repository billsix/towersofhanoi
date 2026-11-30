package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.GoldenTranscriptContract

/** The Kotlin engine against the golden transcripts of the Python oracle. */
class GoldenTranscriptTest : GoldenTranscriptContract() {
    override fun createEngine(discCount: Int): HanoiEngine = KotlinHanoiEngine(discCount = discCount)
}
