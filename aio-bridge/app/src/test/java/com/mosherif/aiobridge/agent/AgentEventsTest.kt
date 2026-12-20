package com.mosherif.aiobridge.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentEventsTest {
    @Test
    fun parsesDataEventsAcrossChunks() {
        val p = SseParser()
        assertEquals(emptyList<String>(), p.feed("data: {\"id\":\"1\",\"ty"))
        assertEquals(listOf("{\"id\":\"1\",\"type\":\"task_done\"}"), p.feed("pe\":\"task_done\"}\n\ndata: {\"id\""))
        assertEquals(listOf("{\"id\":\"2\"}"), p.feed(":\"2\"}\r\n\r\n"))
    }

    @Test
    fun ignoresPings() {
        assertEquals(emptyList<String>(), SseParser().feed(": ping\n\n: ping\n\n"))
    }

    @Test
    fun notificationTextForEachType() {
        val done = AgentEvent.parse("""{"id":"1","type":"task_done","title":"Draft reply","text":"Drafted it."}""")!!
        assertEquals("✓ Draft reply", done.headline())
        assertEquals("Drafted it.", done.body())
        val failed = AgentEvent("2", "task_failed", "Calendar", "")
        assertEquals("✗ Calendar", failed.headline())
        assertEquals("The task stopped.", failed.body())
        val ask = AgentEvent("3", "needs_approval", "Email Dana", "Send the email to Dana")
        assertEquals("Needs your OK: Email Dana", ask.headline())
        assertEquals("Send the email to Dana. Say yes to your agent.", ask.body())
    }

    @Test
    fun badJsonIsNull() {
        assertNull(AgentEvent.parse("not json"))
    }
}
