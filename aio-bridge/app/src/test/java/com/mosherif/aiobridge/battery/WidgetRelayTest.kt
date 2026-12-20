package com.mosherif.aiobridge.battery

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetRelayTest {
    private val sent = mutableListOf<Pair<String, String>>()
    private var hashes = listOf("a", "b")
    private var data = """{"c0":"x"}"""
    private var up = true
    private val relay = WidgetRelay({ hashes }, { data }) { h, body -> if (up) sent += h to body; up }

    @Test
    fun sendsToEveryPairedPlugin() {
        relay.push()
        assertEquals(listOf("a" to data, "b" to data), sent)
    }

    @Test
    fun skipsUnchangedData() {
        relay.push()
        relay.push()
        assertEquals(2, sent.size)
        data = """{"c0":"y"}"""
        relay.push()
        assertEquals(4, sent.size)
    }

    @Test
    fun retriesAfterAFailure() {
        up = false
        relay.push()
        up = true
        relay.push()
        assertEquals(2, sent.size)
    }

    @Test
    fun newPluginGetsCurrentData() {
        relay.push()
        hashes = listOf("a", "b", "c")
        relay.push()
        assertEquals(listOf("c" to data), sent.drop(2))
    }

    @Test
    fun brokenDataSendsNothing() {
        val failing = WidgetRelay({ hashes }, { error("no battery") }) { h, b -> sent += h to b; true }
        failing.push()
        assertEquals(0, sent.size)
    }
}
