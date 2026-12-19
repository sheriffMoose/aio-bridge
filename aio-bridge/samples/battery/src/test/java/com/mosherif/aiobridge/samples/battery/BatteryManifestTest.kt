package com.mosherif.aiobridge.samples.battery

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryManifestTest {
    private val manifest = JSONObject(File("src/main/res/raw/aio_module.json").readText())

    @Test
    fun idAndProtocol() {
        assertEquals("battery", manifest.getString("x-aio-id"))
        assertEquals("aio/1", manifest.getString("x-aio-protocol"))
    }

    @Test
    fun hasLevelAndChanged() {
        val methods = manifest.getJSONArray("methods")
        assertTrue((0 until methods.length()).any { methods.getJSONObject(it).getString("name") == "level" })
        assertTrue(manifest.getJSONObject("x-aio-events").has("changed"))
    }

    @Test
    fun readingFromIntentExtras() {
        assertEquals(Reading(50, true), Reading.of(level = 25, scale = 50, plugged = 1))
        assertEquals(Reading(7, false), Reading.of(level = 7, scale = 100, plugged = 0))
        assertEquals(null, Reading.of(level = -1, scale = 100, plugged = 0))
    }
}
