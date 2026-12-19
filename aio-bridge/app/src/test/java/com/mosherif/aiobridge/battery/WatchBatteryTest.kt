package com.mosherif.aiobridge.battery

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchBatteryTest {
    @Test
    fun readsTheWatchsMessage() {
        val r = WatchBattery.parse("""{"name":"Mostafa's Watch Ultra","percent":72,"charging":true}""".toByteArray(), at = 5)
        assertEquals(WatchBattery.Reading("Mostafa's Watch Ultra", 72, true, 5), r)
    }

    @Test
    fun ignoresBadMessages() {
        assertEquals(null, WatchBattery.parse("""{"name":"W","percent":140}""".toByteArray(), at = 0))
        assertEquals(null, WatchBattery.parse("not json".toByteArray(), at = 0))
    }

    @Test
    fun aReadingGoesStaleAfterHalfAnHour() {
        val r = WatchBattery.Reading("W", 50, false, at = 0)
        assertEquals(true, r.fresh(now = 29 * 60_000L))
        assertEquals(false, r.fresh(now = 31 * 60_000L))
    }
}
