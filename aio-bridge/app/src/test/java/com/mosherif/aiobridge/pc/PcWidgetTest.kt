package com.mosherif.aiobridge.pc

import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real drawing, so the images can be checked and saved
class PcWidgetTest {
    private val values =
        JSONObject("""{"cpu_pct":37,"cpu_temp":71,"cpu_w":88,"ram_pct":96,"ram_gb":30.7,"ping_ms":23,"vram_pct":58,"vram_gb":9.3,"fps":144,"gpu_pct":97,"gpu_temp":72,"gpu_w":310}""")

    @Test
    fun tilesAreThePluginsFirstKeysFilledFromTheDefaultOrder() {
        assertEquals(listOf("cpu_pct", "cpu_temp", "cpu_w", "ram_pct"), PcWidget.keys(emptyList()))
        assertEquals(listOf("fps", "gpu_pct", "cpu_pct", "cpu_temp"), PcWidget.keys(listOf("fps", "bogus", "gpu_pct", "fps")))
        assertEquals(listOf("gpu_w", "fps", "ping_ms", "ram_gb"), PcWidget.keys(listOf("gpu_w", "fps", "ping_ms", "ram_gb", "cpu_pct")))
    }

    @Test
    fun theOtherEightMetricsAreOneLine() {
        assertEquals(
            "CPU 88W · RAM 96% · RAM 30.7GB · PING 23ms · VRAM 58% · VRAM 9.3GB · GPU 72°C · GPU 310W",
            PcWidget.more(values, listOf("cpu_pct", "cpu_temp", "fps", "gpu_pct")),
        )
        assertEquals("CPU --W · FPS --", PcWidget.more(JSONObject().put("cpu_w", JSONObject.NULL), PcWidget.KEYS.filter { it != "cpu_w" && it != "fps" }))
    }

    @Test
    fun onlineSendsTilesAndTextWithoutStatus() {
        val o = JSONObject(PcWidget().update(values, listOf("cpu_pct", "fps")))
        assertEquals("", o.getString("status"))
        assertEquals(true, o.getString("more").startsWith("RAM 96% · RAM 30.7GB"))
        for (i in 0 until 4) {
            assertEquals(o.getString("c$i"), o.getString("e$i"))
            val b = Base64.decode(o.getString("c$i"), Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            assertEquals(100 to 100, b.width to b.height)
        }
    }

    @Test
    fun offlineShowsTheStatusAndDashes() {
        val w = PcWidget()
        val online = JSONObject(w.update(values, emptyList()))
        val o = JSONObject(w.update(null, emptyList(), "PC offline"))
        assertEquals("PC offline", o.getString("status"))
        assertEquals("PC offline", o.getString("more"))
        assertNotEquals(online.getString("c0"), o.getString("c0"))
    }

    @Test
    fun moduleWakesAnAsleepPcThenDrawsWithTheKeptPingAndKeys() {
        val kv = com.mosherif.aiobridge.hub.MemoryKeyValue().apply { put("ping", "1.1.1.1"); put("widget", "fps,gpu_w") }
        val urls = mutableListOf<String>()
        var calls = 0 // the first answer is from a PC that was asleep (no values yet)
        val m = PcModule({ u, _ -> urls += u; JSONObject().put("values", if (calls++ == 0) JSONObject() else values).toString() }, { "http://pc" to "t" }, JSONObject(), kv)
        val o = JSONObject(m.widget(wait = 0))
        assertEquals(listOf("http://pc/v1/metrics?ping=1.1.1.1", "http://pc/v1/metrics?ping=1.1.1.1"), urls)
        assertEquals(true, o.getString("more").startsWith("CPU 88W · RAM 96%"))
        urls.clear()
        m.widget(wait = 0)
        assertEquals(1, urls.size) // already awake (cpu_pct set): no second call
        assertEquals("Set up PC in AIO Bridge", JSONObject(PcModule({ _, _ -> "{}" }, { "" to "" }, JSONObject()).widget(0)).getString("status"))
        assertEquals("PC offline", JSONObject(PcModule({ _, _ -> throw java.io.IOException() }, { "http://pc" to "t" }, JSONObject()).widget(0)).getString("status"))
    }

    /** Writes a real response (an hour of made-up but plausible minutes) for the fixture and the store screenshots. */
    @Test
    fun writesASampleResponse() {
        val w = PcWidget()
        var last = ""
        for (i in 0 until PcWidget.POINTS) {
            val t = i / 6.0
            val v = JSONObject(values.toString())
                .put("cpu_pct", 30 + 25 * Math.sin(t) + i % 7)
                .put("cpu_temp", 62 + 10 * Math.sin(t / 2))
                .put("fps", 120 + 30 * Math.cos(t * 1.3))
                .put("gpu_pct", if (i > 50) 97 else 70 + 20 * Math.sin(t))
            last = w.update(v, listOf("cpu_pct", "cpu_temp", "fps", "gpu_pct"))
        }
        File("build/pc-widget-sample.json").writeText(last)
        File("build/pc-widget-offline.json").writeText(PcWidget().update(null, emptyList(), "PC offline"))
    }
}
