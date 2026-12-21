package com.mosherif.aiobridge.pc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE) // real drawing, so the images can be checked and saved
class PcWidgetTest {
    /** The user's PC, for the fixture and the store screenshots. */
    private val values =
        JSONObject("""{"cpu_pct":41,"cpu_temp":59,"cpu_w":110.2,"ram_pct":77,"ram_gb":24.4,"ping_ms":12,"vram_pct":39,"vram_gb":6.3,"fps":231,"gpu_pct":58,"gpu_temp":55,"gpu_w":150.4}""")
    private val one = PcWidget.Layout(1, 1, listOf("fps"))
    private val four = PcWidget.Layout(4, 4, PcWidget.KEYS + List(4) { null })

    private fun quarters(o: JSONObject) =
        (0 until 4).map { i ->
            Base64.decode(o.getString("c$i"), Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        }

    /** Lit pixels (alpha above the faint separators) in [b]'s rectangle. */
    private fun lit(b: Bitmap, x0: Int = 0, y0: Int = 0, x1: Int = b.width, y1: Int = b.height) =
        (y0 until y1).sumOf { y -> (x0 until x1).count { x -> (b.getPixel(x, y) ushr 24) > 0 && (b.getPixel(x, y) and 0xff) > 0x40 } }

    @Test
    fun cellsSplitTheCanvasLikeThePlugin() {
        assertEquals(android.graphics.Rect(0, 0, 66, 50), PcWidget.cellRect(PcWidget.DEFAULT_LAYOUT, 0))
        assertEquals(android.graphics.Rect(132, 150, 200, 200), PcWidget.cellRect(PcWidget.DEFAULT_LAYOUT, 11))
        assertEquals(android.graphics.Rect(0, 0, 200, 200), PcWidget.cellRect(one, 0))
        assertEquals(android.graphics.Rect(150, 150, 200, 200), PcWidget.cellRect(four, 15))
    }

    @Test
    fun theGridComesAsFourQuartersWithStatus() {
        for (l in listOf(one, PcWidget.DEFAULT_LAYOUT, four)) {
            val o = JSONObject(PcWidget.update(values, l))
            assertEquals("", o.getString("status"))
            assertEquals(false, o.has("more"))
            quarters(o).forEach { assertEquals(100 to 100, it.width to it.height) }
        }
    }

    @Test
    fun oneByOneIsBigAndEmptyCellsAreBlank() {
        // 1x1: the value runs well past the top-left quarter.
        val q = quarters(JSONObject(PcWidget.update(values, one)))
        assertTrue(lit(q[2]) > 200)
        // 4x4: the last row (cells 12-15) is empty: nothing lit below y 150 of the bottom quarters.
        val g = quarters(JSONObject(PcWidget.update(values, four)))
        assertEquals(0, lit(g[2], y0 = 51) + lit(g[3], y0 = 51))
        assertTrue(lit(g[2], y1 = 50) > 50)
    }

    @Test
    fun aHotTileGetsAFrame() {
        val l = PcWidget.Layout(2, 2, listOf("cpu_pct", null, null, null))
        val cool = quarters(JSONObject(PcWidget.update(values, l)))[0]
        val hot = quarters(JSONObject(PcWidget.update(JSONObject(values.toString()).put("cpu_pct", 97), l)))[0]
        assertEquals(0, lit(cool, 97, 30, 100, 70)) // the right edge, beside the value
        assertTrue(lit(hot, 97, 30, 100, 70) > 20)
    }

    @Test
    fun expandedIsTheGridAsTextColumns() {
        val o = JSONObject(PcWidget.update(values, PcWidget.DEFAULT_LAYOUT))
        assertEquals("CPU\n41 %\nRAM\n77 %\nVRAM\n39 %\nGPU\n58 %", o.getString("x0"))
        assertEquals("CPU\n59 °C\nRAM\n24.4 GB\nVRAM\n6.3 GB\nGPU\n55 °C", o.getString("x1"))
        assertEquals("CPU\n110 W\nPING\n12 ms\nFPS\n231\nGPU\n150 W", o.getString("x2"))
        assertEquals("", o.getString("x3")) // 3 cols: the 4th column is empty
        // An empty cell keeps its two lines; hot gets " !"; missing is "--".
        val l = PcWidget.Layout(2, 2, listOf("cpu_pct", null, null, "fps"))
        val t = PcWidget.columns(l, JSONObject(values.toString()).put("cpu_pct", 97).put("fps", JSONObject.NULL))
        assertEquals(listOf("CPU\n97 % !\n\n", "\n\nFPS\n--", "", ""), t)
        val g = PcWidget.columns(four, JSONObject(values.toString()).put("fps", 12).put("gpu_temp", 88))
        assertEquals("CPU\n41 %\nRAM\n24.4 GB\nFPS\n12 !\n\n", g[0])
        assertEquals("CPU\n110 W\nVRAM\n39 %\nGPU\n88 °C !\n\n", g[2])
        g.forEach { assertTrue(it.toByteArray().size <= 512) }
    }

    @Test
    fun offlineShowsTheStatusAndDashes() {
        val online = JSONObject(PcWidget.update(values, PcWidget.DEFAULT_LAYOUT))
        val o = JSONObject(PcWidget.update(null, PcWidget.DEFAULT_LAYOUT, "PC offline"))
        assertEquals("PC offline", o.getString("status"))
        assertNotEquals(online.getString("c0"), o.getString("c0"))
        assertEquals("CPU\n--\nRAM\n--\nVRAM\n--\nGPU\n--", o.getString("x0"))
    }

    @Test
    fun moduleWakesAnAsleepPcThenDrawsWithTheKeptPingAndLayout() {
        val kv = com.mosherif.aiobridge.hub.MemoryKeyValue().apply { put("ping", "1.1.1.1"); put("layout", PcWidget.json(one).toString()) }
        val urls = mutableListOf<String>()
        var calls = 0 // the first answer is from a PC that was asleep (no values yet)
        val m = PcModule({ u, _ -> urls += u; JSONObject().put("values", if (calls++ == 0) JSONObject() else values).toString() }, { "http://pc" to "t" }, JSONObject(), kv)
        val o = JSONObject(m.widget(wait = 0))
        assertEquals(listOf("http://pc/v1/metrics?ping=1.1.1.1", "http://pc/v1/metrics?ping=1.1.1.1"), urls)
        assertEquals(JSONObject(PcWidget.update(values, one)).getString("c0"), o.getString("c0"))
        urls.clear()
        m.widget(wait = 0)
        assertEquals(1, urls.size) // already awake (cpu_pct set): no second call
        assertEquals("Set up PC in AIO Bridge", JSONObject(PcModule({ _, _ -> "{}" }, { "" to "" }, JSONObject()).widget(0)).getString("status"))
        assertEquals("PC offline", JSONObject(PcModule({ _, _ -> throw java.io.IOException() }, { "http://pc" to "t" }, JSONObject()).widget(0)).getString("status"))
    }

    /** Writes real responses for the fixture and the store screenshots (and other grids, to look at). */
    @Test
    fun writesSampleResponses() {
        File("build/pc-widget-sample.json").writeText(PcWidget.update(values, PcWidget.DEFAULT_LAYOUT))
        File("build/pc-widget-1x1.json").writeText(PcWidget.update(values, one))
        File("build/pc-widget-4x4.json").writeText(PcWidget.update(JSONObject(values.toString()).put("gpu_temp", 88), four))
        File("build/pc-widget-offline.json").writeText(PcWidget.update(null, PcWidget.DEFAULT_LAYOUT, "PC offline"))
    }
}
