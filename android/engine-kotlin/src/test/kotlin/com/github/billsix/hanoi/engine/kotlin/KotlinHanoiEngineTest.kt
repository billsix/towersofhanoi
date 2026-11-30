package com.github.billsix.hanoi.engine.kotlin

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.HanoiEngineContract

/** The Kotlin engine against the cases every engine must pass. */
class KotlinHanoiEngineTest : HanoiEngineContract() {
    override fun createEngine(discCount: Int): HanoiEngine = KotlinHanoiEngine(discCount = discCount)
}
