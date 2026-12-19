package com.mosherif.aiobridge.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {
    @Test
    fun doublesUpToCap() {
        val b = Backoff()
        assertEquals(listOf(100L, 200L, 400L, 800L), List(4) { b.next() })
        repeat(20) { b.next() }
        assertEquals(30_000L, b.next())
    }

    @Test
    fun resetStartsOver() {
        val b = Backoff()
        repeat(5) { b.next() }
        b.reset()
        assertEquals(100L, b.next())
    }
}
