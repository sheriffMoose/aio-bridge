package com.mosherif.aiobridge.battery

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryStatusTest {
    private val manifest = JSONObject(File("src/main/res/raw/battery_module.json").readText())

    @Test
    fun manifestIsTheBuiltInBatteryModule() {
        assertEquals("battery", manifest.getString("x-aio-id"))
        assertEquals("Battery Status", manifest.getJSONObject("info").getString("title"))
        val methods = manifest.getJSONArray("methods").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }
        assertEquals(listOf("level", "devices"), methods)
        assertTrue(manifest.getJSONObject("x-aio-events").let { it.has("changed") && it.has("devices_changed") })
    }

    @Test
    fun readingFromIntentExtras() {
        assertEquals(Reading(50, true), Reading.of(level = 25, scale = 50, plugged = 1))
        assertEquals(null, Reading.of(level = -1, scale = 100, plugged = 0))
    }

    @Test
    fun deviceKindsFromBluetoothClass() {
        assertEquals("audio", Gadget.kind(0x0400))
        assertEquals("watch", Gadget.kind(0x0700))
        assertEquals("other", Gadget.kind(0x0100))
    }

    @Test
    fun onlyDevicesThatReportALevel() {
        assertEquals(null, Gadget.of("Buds", 0x0400, -1))
        assertEquals(Gadget("Buds", "audio", 60), Gadget.of("Buds", 0x0400, 60))
    }

    @Test
    fun ringFromEvenBle() = assertEquals(listOf(Gadget("Even R1", "ring", 96)), ringGadget(EvenLevels(null, EvenLevel(96, false))))

    @Test
    fun noRingWithoutAnswer() = assertTrue(ringGadget(EvenLevels(EvenLevel(85, false), null)).isEmpty())
}
