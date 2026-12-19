package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventHubTest {
    private var now = 1_000_000L
    private val hub = EventHub { now }

    private fun p(n: Int) = JSONObject().put("n", n)

    @Test
    fun returnsBuffered() {
        hub.publish("tv.state", p(1))
        val (cursor, events) = hub.poll(setOf("tv.state"), 0, 0)
        assertEquals(1, events.size)
        assertEquals("tv.state", events[0].getString("method"))
        assertEquals(1, events[0].getJSONObject("params").getInt("n"))
        assertTrue(cursor > 0)
    }

    @Test
    fun blocksUntilPublish() {
        Thread {
            Thread.sleep(100)
            hub.publish("tv.state", p(2))
        }.start()
        val t0 = System.currentTimeMillis()
        val (_, events) = hub.poll(setOf("tv.state"), 0, 3000)
        assertEquals(1, events.size)
        assertTrue(System.currentTimeMillis() - t0 < 1000)
    }

    @Test
    fun timeoutReturnsEmpty() {
        hub.publish("other.x", p(1))
        val (cursor, events) = hub.poll(setOf("tv.state"), 0, 50)
        assertTrue(events.isEmpty())
        assertEquals(hub.poll(emptySet(), 0, 0).first, cursor)
    }

    @Test
    fun resumesFromCursor() {
        hub.publish("tv.state", p(1))
        val (c1, _) = hub.poll(setOf("tv.state"), 0, 0)
        hub.publish("tv.state", p(2))
        hub.publish("tv.state", p(3))
        val (_, events) = hub.poll(setOf("tv.state"), c1, 0)
        assertEquals(listOf(2, 3), events.map { it.getJSONObject("params").getInt("n") })
    }

    @Test
    fun dropsOlderThan60s() {
        hub.publish("tv.state", p(1))
        now += 61_000
        hub.publish("tv.state", p(2))
        assertEquals(listOf(2), hub.poll(setOf("tv.state"), 0, 0).second.map { it.getJSONObject("params").getInt("n") })
    }

    @Test
    fun keeps100PerTopic() {
        repeat(150) { hub.publish("tv.state", p(it)) }
        val events = hub.poll(setOf("tv.state"), 0, 0).second
        assertEquals(100, events.size)
        assertEquals(50, events.first().getJSONObject("params").getInt("n"))
    }

    @Test
    fun waitingIsVisible() {
        assertFalse(hub.waitingFor("tv"))
        val t = Thread { hub.poll(setOf("tv.state"), 0, 500) }.apply { start() }
        Thread.sleep(100)
        assertTrue(hub.waitingFor("tv"))
        t.join()
        assertFalse(hub.waitingFor("tv"))
    }

    @Test
    fun filtersUngrantedTopics() {
        hub.publish("tv.state", p(1))
        hub.publish("battery.changed", p(2))
        val h = RpcHandler({ emptyList() }, mapOf("hub.events" to hub.builtin(waitMs = 0)), Executors.newCachedThreadPool())
        val body = """{"jsonrpc":"2.0","id":1,"method":"hub.events","params":{"topics":["tv.state","battery.changed"]}}"""
        val r = JSONObject(h.handle(body, RpcHandler.Caller(setOf("tv")))!!).getJSONObject("result")
        val events = r.getJSONArray("events")
        assertEquals(1, events.length())
        assertEquals("tv.state", events.getJSONObject(0).getString("method"))
        assertTrue(r.getLong("cursor") > 0)
    }

    @Test
    fun badTopicsAreInvalidParams() {
        val h = RpcHandler({ emptyList() }, mapOf("hub.events" to hub.builtin(waitMs = 0)), Executors.newCachedThreadPool())
        val body = """{"jsonrpc":"2.0","id":1,"method":"hub.events","params":{"topics":"tv.state"}}"""
        assertEquals(Rpc.INVALID_PARAMS, JSONObject(h.handle(body, RpcHandler.Caller(setOf("tv")))!!).getJSONObject("error").getInt("code"))
    }

    @Test
    fun pollWakesTheModule() {
        val woken = mutableListOf<String>()
        hub.onWait = { woken += it }
        hub.poll(setOf("battery.changed", "tv.state"), 0, 0)
        assertEquals(setOf("battery", "tv"), woken.toSet())
    }

    @Test
    fun cursorFromBeforeARestartGetsEverything() {
        // a plugin still holding cursor 50 from the previous hub process must not wait 25 s or lose events
        hub.publish("tv.state", p(1))
        hub.publish("tv.state", p(2))
        val t0 = System.currentTimeMillis()
        val (_, events) = hub.poll(setOf("tv.state"), 50, 3000)
        assertTrue(System.currentTimeMillis() - t0 < 1000)
        assertEquals(listOf(1, 2), events.map { it.getJSONObject("params").getInt("n") })
    }
}
