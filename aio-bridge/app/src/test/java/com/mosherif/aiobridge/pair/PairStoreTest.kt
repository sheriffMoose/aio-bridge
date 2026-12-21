package com.mosherif.aiobridge.pair

import com.mosherif.aiobridge.hub.MemoryKeyValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairStoreTest {
    private val kvs = HashMap<String, MemoryKeyValue>()
    private val switched = ArrayList<Pair<String, Boolean>>()
    private val changed = ArrayList<String>()
    private val found = FoundList { 0L }
    private val store = PairStore({ kvs.getOrPut(it) { MemoryKeyValue() } }, found, { a, on -> switched.add(a to on) }, { changed.add(it) })

    private fun offer(url: String = "http://100.84.78.41:18795", token: String = "t1", host: String = "DESKTOP-ORION", app: String = "pc") =
        Offer(app, url, token, host)

    @Test
    fun pairedPcUpdateLeavesOnOff() {
        store.pair(offer())
        switched.clear()
        changed.clear()
        assertEquals(200, store.handle(offer(token = "t2")))
        assertEquals("t2", kvs["pc"]!!.get("token"))
        assertEquals(emptyList<Pair<String, Boolean>>(), switched)
        assertEquals(listOf("pc"), changed)
        changed.clear()
        assertEquals(200, store.handle(offer(token = "t2")))
        assertEquals(emptyList<String>(), changed) // nothing differed
    }

    @Test
    fun pairedHostMovesUrl() {
        store.pair(offer())
        assertEquals(200, store.handle(offer(url = "http://100.84.78.42:18795", token = "t1")))
        assertEquals("http://100.84.78.42:18795", store.saved("pc")!!.url)
    }

    @Test
    fun hostNameAloneDoesNotTakeOver() {
        store.pair(offer())
        val other = offer(url = "http://100.84.78.99:18795", token = "u")
        assertEquals(202, store.handle(other))
        assertEquals("http://100.84.78.41:18795", store.saved("pc")!!.url)
        assertEquals("t1", store.saved("pc")!!.token)
        assertEquals(listOf(other), found.list("pc"))
    }

    @Test
    fun newPcIsHeld() {
        assertEquals(202, store.handle(offer()))
        assertEquals(listOf(offer()), found.list("pc"))
        assertNull(store.saved("pc"))
        assertEquals(emptyList<Pair<String, Boolean>>(), switched)
    }

    @Test
    fun pairSavesAndSwitchesOn() {
        store.handle(offer())
        store.pair(offer())
        assertEquals("http://100.84.78.41:18795", kvs["pc"]!!.get("url"))
        assertEquals("t1", kvs["pc"]!!.get("token"))
        assertEquals("DESKTOP-ORION", kvs["pc"]!!.get("paired_host"))
        assertEquals(listOf("pc" to true), switched)
        assertEquals(emptyList<Offer>(), found.list("pc"))
    }

    @Test
    fun forgetClears() {
        store.pair(offer())
        store.forget("pc")
        assertNull(store.saved("pc"))
        assertNull(kvs["pc"]!!.get("paired_host"))
        assertNull(kvs["pc"]!!.get("token"))
    }

    @Test
    fun forgetAgentSwitchesOff() {
        store.pair(offer(app = "agent"))
        switched.clear()
        store.forget("agent")
        assertEquals(listOf("agent" to false), switched)
    }
}
