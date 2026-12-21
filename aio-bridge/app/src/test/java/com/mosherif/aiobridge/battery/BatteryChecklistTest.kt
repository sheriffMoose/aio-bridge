package com.mosherif.aiobridge.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryChecklistTest {
    private fun rows(nearby: Boolean = true, bt: Boolean = true, glasses: Boolean = true, notif: Boolean = true, unrestricted: Boolean = true, ring: Boolean = true) =
        BatteryChecklist.rows(nearby, bt, glasses, notif, unrestricted, ring)

    @Test
    fun allDoneNeedsNothing() = assertFalse(BatteryChecklist.needsSetup(rows()))

    @Test
    fun missingRingIsOnlyOptional() = assertFalse(BatteryChecklist.needsSetup(rows(ring = false)))

    @Test
    fun missingNearbyBlocksGlasses() {
        val r = rows(nearby = false)
        assertTrue(BatteryChecklist.needsSetup(r))
        val glasses = r.first { it.title == BatteryChecklist.GLASSES }
        assertFalse(glasses.done)
        assertEquals("Needs Nearby devices and Bluetooth", glasses.detail)
    }

    @Test
    fun rowsInFixOrder() =
        assertEquals(listOf("Bluetooth", "Nearby devices", "Glasses", "Ring", "Notifications", "Battery unrestricted"), rows().map { it.title })
}
