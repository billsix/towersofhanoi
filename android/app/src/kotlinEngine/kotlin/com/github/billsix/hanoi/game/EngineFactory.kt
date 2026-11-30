package com.github.billsix.hanoi.game

import com.github.billsix.hanoi.engine.HanoiEngine
import com.github.billsix.hanoi.engine.kotlin.KotlinHanoiEngine

/**
 * Makes the engine the app plays on, with a fresh game of [discCount] discs.
 *
 * This is the only place in the app that names an engine implementation; everything else
 * sees the [HanoiEngine] interface. This file is the `kotlinEngine` flavour's: the engine is
 * the one written in Kotlin. The `rustEngine` flavour has a file of the same name.
 */
fun createEngine(discCount: Int): HanoiEngine = KotlinHanoiEngine(discCount = discCount)
