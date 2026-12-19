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
}
