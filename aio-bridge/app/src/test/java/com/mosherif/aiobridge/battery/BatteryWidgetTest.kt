package com.mosherif.aiobridge.battery

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryWidgetTest {
    private fun dev(name: String, kind: String, percent: Int) = JSONObject().put("name", name).put("kind", kind).put("percent", percent)

    @Test
    fun phoneGlassesThenDevicesAtMostFour() {
        val list =
            BatteryWidget.entries(
                phone = BatteryWidget.Entry("Mostafa's Z Fold7", 82, "phone", true),
                glasses = 100,
                devices = JSONArray().put(dev("Even R1", "ring", 60)).put(dev("Mostafa's Buds3", "audio", 99)).put(dev("Watch", "watch", 5)),
            )
        assertEquals(
            listOf(
                BatteryWidget.Entry("Z Fold7", 82, "phone", true),
                BatteryWidget.Entry("Even G2", 100, "glasses"),
                BatteryWidget.Entry("Even R1", 60, "ring"),
                BatteryWidget.Entry("Buds3", 99, "audio"),
            ),
            list,
        )
        assertEquals("Z Fold7 82% · Even G2 100% · Even R1 60% · Buds3 99%", BatteryWidget.summary(list))
    }

    @Test
    fun unknownLevelsAreLeftOut() {
        val list = BatteryWidget.entries(phone = null, glasses = null, devices = JSONArray())
        assertEquals(emptyList<BatteryWidget.Entry>(), list)
        assertEquals("Open Battery Status on the glasses", BatteryWidget.summary(list))
    }

    @Test
    fun cardGaugesGrowWhenThereAreFewer() {
        val one = BatteryWidget.cells(1, 200, 200)
        val two = BatteryWidget.cells(2, 200, 200)
        val four = BatteryWidget.cells(4, 200, 200)
        assertEquals(true, one[0].r > two[0].r && two[0].r >= four[0].r)
        assertEquals(listOf(two[0].cy, two[0].cy), two.map { it.cy }) // two sit side by side
        assertEquals(2, four.map { it.cy }.distinct().size) // four make a 2x2 grid
    }

    @Test
    fun expandedRowSpreadsAcrossTheWidthAndEverythingFits() {
        val three = BatteryWidget.cells(3, 400, 100)
        assertEquals(listOf(67f, 200f, 333f), three.map { Math.round(it.cx).toFloat() })
        for ((w, h) in listOf(200 to 200, 400 to 100)) for (n in 1..4) for (c in BatteryWidget.cells(n, w, h)) {
            assertEquals(true, c.cx - c.r >= 0 && c.cx + c.r <= w && c.cy - c.r >= 0)
            assertEquals(true, c.cy + c.r + BatteryWidget.BELOW <= h) // percent and name fit under the ring
        }
    }
}
