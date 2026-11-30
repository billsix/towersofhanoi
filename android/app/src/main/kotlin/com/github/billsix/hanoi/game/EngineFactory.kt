package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.kotlin.KotlinHanoiEngine

/**
 * Makes the engine the app plays on, with a fresh game of [discCount] discs.
 *
 * This is the only place in the app that names an engine implementation; everything else
 * sees the [HanoiEngine] interface.
 */
fun createEngine(discCount: Int): HanoiEngine = KotlinHanoiEngine(discCount = discCount)
