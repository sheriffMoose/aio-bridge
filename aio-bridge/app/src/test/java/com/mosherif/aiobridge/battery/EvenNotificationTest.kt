package com.mosherif.aiobridge.battery

import org.junit.Assert.assertEquals
import org.junit.Test

class EvenNotificationTest {
    @Test
    fun readsGlassesAndRingFromTheEvenAppsLine() {
        assertEquals(mapOf("g2" to 47, "ring1" to 60), EvenNotification.parse("G2: 47%  R1: 60%"))
    }

    @Test
    fun skipsWhatIsMissingOrOutOfRange() {
        assertEquals(mapOf("g2" to 5), EvenNotification.parse("G2: 5%"))
        assertEquals(emptyMap<String, Int>(), EvenNotification.parse("Connecting… R1: 140%"))
        assertEquals(emptyMap<String, Int>(), EvenNotification.parse(null))
    }
}
