package com.mosherif.aiobridge.tv

/** Reconnect delays: 100 ms doubling to 30 s, as androidtvremote2 does. */
class Backoff {
    private var next = FIRST

    fun next(): Long = next.also { next = minOf(next * 2, CAP) }

    fun reset() {
        next = FIRST
    }

    private companion object {
        const val FIRST = 100L
        const val CAP = 30_000L
    }
}
