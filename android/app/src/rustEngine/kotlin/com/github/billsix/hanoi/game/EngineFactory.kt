package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.rust.RustHanoiEngine

/**
 * Makes the engine the app plays on, with a fresh game of [discCount] discs.
 *
 * This is the only place in the app that names an engine implementation; everything else
 * sees the [HanoiEngine] interface. This file is the `rustEngine` flavour's: the engine is the
 * Rust crate, reached through UniFFI. The `kotlinEngine` flavour has a file of the same name.
 */
fun createEngine(discCount: Int): HanoiEngine = RustHanoiEngine(discCount = discCount)
