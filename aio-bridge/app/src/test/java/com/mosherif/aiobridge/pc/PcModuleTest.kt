package com.mosherif.aiobridge.pc

import com.mosherif.aiobridge.hub.MemoryKeyValue
import com.mosherif.aiobridge.sdk.AioError
import java.io.File
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcModuleTest {
    private val manifest = JSONObject(File("src/main/res/raw/pc_module.json").readText())

    private fun module(config: Pair<String, String> = "http://pc" to "t", fetch: (String, String) -> String = { _, _ -> "{}" }) =
        PcModule(fetch, { config }, manifest)

    @Test
    fun manifestIsThePcModule() {
        assertEquals("pc", manifest.getString("x-aio-id"))
        assertEquals("PC Stats", manifest.getJSONObject("info").getString("title"))
        val methods = manifest.getJSONArray("methods").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }
        assertEquals(listOf("metrics"), methods)
    }

    @Test
    fun notConfiguredIsError1() {
        val m = module("" to "")
        assertEquals(1, assertThrows(AioError::class.java) { m.call("metrics", JSONObject()) }.code)
        assertEquals("Not set up", m.status)
    }

    @Test
    fun returnsTheServerJson() {
        var seen = ""
        val m = module(fetch = { u, t -> seen = "$u $t"; """{"ts":1,"values":{}}""" })
        assertEquals(1, (m.call("metrics", JSONObject()) as JSONObject).getInt("ts"))
        assertEquals("http://pc/v1/metrics t", seen)
        assertEquals("Connected", m.status)
    }

    @Test
    fun sendsAValidPingHostAndIgnoresABadOne() {
        var seen = ""
        val m = module(fetch = { u, _ -> seen = u; "{}" })
        m.call("metrics", JSONObject().put("ping", "1.1.1.1"))
        assertEquals("http://pc/v1/metrics?ping=1.1.1.1", seen)
        m.call("metrics", JSONObject().put("ping", "-t&x=1"))
        assertEquals("http://pc/v1/metrics", seen)
    }

    @Test
    fun ioFailureIsError2() {
        val m = module(fetch = { _, _ -> throw IOException("down") })
        assertEquals(2, assertThrows(AioError::class.java) { m.call("metrics", JSONObject()) }.code)
        assertEquals("Can't reach the PC", m.status)
    }

    @Test
    fun keepsTheWidgetKeysAndPingHostForTheWidget() {
        val kv = MemoryKeyValue()
        val m = PcModule({ _, _ -> "{}" }, { "" to "" }, manifest, kv) // kept even before the PC is set up
        runCatching { m.call("metrics", JSONObject().put("ping", "1.1.1.1").put("widget", JSONArray(listOf("fps", "bogus", "fps", 3, "gpu_w", "cpu_pct", "ram_gb")))) }
        assertEquals("fps,gpu_w,cpu_pct,ram_gb", kv.get("widget"))
        assertEquals("1.1.1.1", kv.get("ping"))
        runCatching { m.call("metrics", JSONObject().put("ping", "-t").put("widget", JSONArray(listOf("bogus")))) }
        assertEquals("fps,gpu_w,cpu_pct,ram_gb", kv.get("widget")) // nothing valid: keep the last
        assertEquals("1.1.1.1", kv.get("ping"))
    }

    @Test
    fun manifestDeclaresTheWidgetParam() {
        val params = manifest.getJSONArray("methods").getJSONObject(0).getJSONArray("params")
        assertEquals(listOf("ping", "widget"), (0 until params.length()).map { params.getJSONObject(it).getString("name") })
    }
}
