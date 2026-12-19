package com.mosherif.aiobridge.hub

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DevicesTest {
    private var now = 0L
    private val devices = Devices { now }
    private val caller = RpcHandler.Caller(setOf("tv"), "http://a")
    private fun report(p: String) = devices.builtin().run(JSONObject(p), caller)

    @Test
    fun keepsTheLatestReportPerDevice() {
        report("""{"model":"g2","battery":80,"charging":false}""")
        report("""{"model":"g2","battery":79}""")
        assertEquals(79, devices.latest("g2")!!.battery)
        assertEquals(false, devices.latest("g2")!!.charging)
        assertNull(devices.latest("ring1"))
    }

    @Test
    fun oldReportsExpire() {
        report("""{"model":"ring1","battery":40,"charging":true}""")
        now += Devices.FRESH_MS + 1
        assertNull(devices.latest("ring1"))
    }

    @Test
    fun rejectsBadReports() {
        for (bad in listOf("""{"model":"g2","battery":101}""", """{"model":"tv","battery":5}""", """{"battery":5}""")) {
            assertEquals(-32602, assertThrows(HubError::class.java) { report(bad) }.code)
        }
    }
}
