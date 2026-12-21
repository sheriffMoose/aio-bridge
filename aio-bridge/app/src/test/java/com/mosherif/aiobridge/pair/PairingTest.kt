package com.mosherif.aiobridge.pair

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val url = "http://100.84.78.41:18795"
    private val tok = "t".repeat(32)
    private fun offer(u: String = url, host: String = "PC", app: String = "pc", token: String = tok) = Offer(app, u, token, host)

    @Test
    fun sameUrlIsSamePc() = assertTrue(Pairing.samePc(Saved(url, tok, null), offer()))

    @Test
    fun pairedHostMatchesWhenUrlChanged() =
        assertTrue(Pairing.samePc(Saved(url, tok, "PC"), offer(u = "http://100.84.78.42:18795")))

    @Test
    fun sameHostDifferentTokenIsNotSamePc() =
        assertFalse(Pairing.samePc(Saved(url, tok, "PC"), offer(u = "http://100.84.78.42:18795", token = "u".repeat(32))))

    @Test
    fun typedSetupMatchesByUrlOnly() =
        assertFalse(Pairing.samePc(Saved(url, tok, null), offer(u = "http://100.84.78.42:18795")))

    @Test
    fun nullSavedIsNotSame() = assertFalse(Pairing.samePc(null, offer()))

    @Test
    fun foundListKeepsBoth() {
        val f = FoundList { 0L }
        f.put(offer())
        f.put(offer(u = "http://100.84.78.42:18795", host = "B"))
        f.put(offer(app = "agent"))
        assertEquals(2, f.list("pc").size)
        f.remove("pc", url)
        assertEquals(listOf("http://100.84.78.42:18795"), f.list("pc").map { it.url })
        assertEquals(1, f.list("agent").size)
    }

    @Test
    fun entryExpiresAfterThreeMinutes() {
        var t = 1000L
        val f = FoundList { t }
        var changes = 0
        f.put(offer())
        f.onChange = { changes++ }
        t = 1000 + 179999
        assertEquals(1, f.list("pc").size)
        assertEquals(0, changes)
        t = 1000 + 180001
        assertTrue(f.list("pc").isEmpty())
        assertEquals(1, changes)
    }

    @Test
    fun putSweepsExpiredEntries() {
        var t = 0L
        val f = FoundList { t }
        f.put(offer())
        t = 180001
        f.put(offer(u = "http://100.84.78.42:18795", host = "B"))
        assertEquals(listOf("http://100.84.78.42:18795"), f.list("pc").map { it.url })
    }

    @Test
    fun putRefreshesSeenAt() {
        var t = 0L
        val f = FoundList { t }
        f.put(offer())
        t = 100000
        f.put(offer())
        t = 250000
        assertEquals(1, f.list("pc").size)
    }

    @Test
    fun putAndRemoveFireOnChange() {
        val f = FoundList { 0L }
        var changes = 0
        f.onChange = { changes++ }
        f.put(offer())
        f.remove("pc", url)
        f.remove("pc", url)
        assertEquals(2, changes)
    }
}
