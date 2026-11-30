package com.github.billsix.hanoi.engine.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinHanoiEngineTest {
    @Test
    fun remembersItsDiscCount() {
        assertEquals(3, KotlinHanoiEngine(discCount = 3).discCount)
    }
}
