package com.github.billsix.hanoi.engine

/** The engine as the app sees it; filled in by the engine port. */
interface HanoiEngine {
    /** The number of discs in the current game. */
    val discCount: Int
}
