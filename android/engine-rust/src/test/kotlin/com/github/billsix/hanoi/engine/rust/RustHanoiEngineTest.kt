package com.github.billsix.hanoi.engine.rust

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.testkit.HanoiEngineContract

/**
 * The Rust engine against the cases every engine must pass. The library under test is the
 * wrapper crate built for the build machine, loaded through JNA's desktop jar.
 */
class RustHanoiEngineTest : HanoiEngineContract() {
    override fun createEngine(discCount: Int): HanoiEngine = RustHanoiEngine(discCount = discCount)

}
