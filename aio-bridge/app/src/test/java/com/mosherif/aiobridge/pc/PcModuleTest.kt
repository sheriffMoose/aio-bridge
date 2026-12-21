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
    fun keepsAValidLayoutAndPingHostForTheWidgetAndIgnoresWidgetKeys() {
        val kv = MemoryKeyValue()
        val m = PcModule({ _, _ -> "{}" }, { "" to "" }, manifest, kv) // kept even before the PC is set up
        val layout = JSONObject("""{"cols":2,"rows":2,"cells":["fps",null,"gpu_w","fps"]}""")
        runCatching { m.call("metrics", JSONObject().put("ping", "1.1.1.1").put("layout", layout).put("widget", JSONArray(listOf("cpu_w")))) }
        assertEquals(PcWidget.Layout(2, 2, listOf("fps", null, "gpu_w", "fps")), PcWidget.layout(JSONObject(kv.get("layout")!!)))
        assertEquals("1.1.1.1", kv.get("ping"))
        assertEquals(null, kv.get("widget"))
        for (bad in listOf(
            """{"cols":5,"rows":1,"cells":[null,null,null,null,null]}""",
            """{"cols":2,"rows":2,"cells":["fps"]}""",
            """{"cols":1,"rows":1,"cells":["bogus"]}""",
            """{"cols":1,"rows":1,"cells":[3]}""",
            """{"rows":1,"cells":["fps"]}""",
        )) {
            runCatching { m.call("metrics", JSONObject().put("ping", "-t").put("layout", JSONObject(bad))) }
            assertEquals(null, PcWidget.layout(JSONObject(bad)))
        }
        assertEquals(PcWidget.Layout(2, 2, listOf("fps", null, "gpu_w", "fps")), PcWidget.layout(JSONObject(kv.get("layout")!!))) // keep the last
        assertEquals("1.1.1.1", kv.get("ping"))
    }

    @Test
    fun manifestDeclaresTheLayoutAndOldWidgetParams() {
        val params = manifest.getJSONArray("methods").getJSONObject(0).getJSONArray("params")
        assertEquals(listOf("ping", "widget", "layout", "widgetRefresh"), (0 until params.length()).map { params.getJSONObject(it).getString("name") })
        val schema = params.getJSONObject(2).getJSONObject("schema")
        assertEquals(null, com.mosherif.aiobridge.hub.Schema.check(schema, PcWidget.json(PcWidget.DEFAULT_LAYOUT)))
    }

    @Test
    fun keepsAValidWidgetRefreshAndIgnoresOthers() {
        val m = PcModule({ _, _ -> "{}" }, { "http://pc" to "t" }, manifest)
        assertEquals(60L, m.widgetRefresh())
        m.call("metrics", JSONObject().put("widgetRefresh", 15))
        assertEquals(15L, m.widgetRefresh())
        for (bad in listOf<Any>(20, 0, -1, 3600, "x")) m.call("metrics", JSONObject().put("widgetRefresh", bad))
        m.call("metrics", JSONObject())
        assertEquals(15L, m.widgetRefresh()) // keep the last
        m.call("metrics", JSONObject().put("widgetRefresh", 300))
        assertEquals(300L, m.widgetRefresh())
        val schema = manifest.getJSONArray("methods").getJSONObject(0).getJSONArray("params").getJSONObject(3).getJSONObject("schema")
        assertEquals(null, com.mosherif.aiobridge.hub.Schema.check(schema, 30))
        assertEquals(false, com.mosherif.aiobridge.hub.Schema.check(schema, 20) == null)
    }
}
