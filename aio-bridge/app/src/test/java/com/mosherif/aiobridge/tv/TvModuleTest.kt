package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.core.BridgeResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvModuleTest {
    private class FakeTv(override var state: TvState, private val ok: Boolean = true) : TvLink {
        val sent = mutableListOf<Int>()

        override fun send(keyCode: Int): Boolean {
            if (state != TvState.CONNECTED || !ok) return false
            sent += keyCode
            return true
        }
    }

    private fun module(tv: FakeTv?, name: String? = "Living Room TV") = TvModule({ tv }, { name })

    private fun error(r: BridgeResponse) = JSONObject(r.json!!).getString("error")

    @Test
    fun statusUnpaired() {
        val r = module(null, null).handle("GET", "/status")!!
        assertEquals(200, r.status)
        val j = JSONObject(r.json!!)
        assertEquals(false, j.getBoolean("paired"))
        assertEquals(false, j.getBoolean("connected"))
        assertEquals(true, j.isNull("name"))
    }

    @Test
    fun statusConnected() {
        val j = JSONObject(module(FakeTv(TvState.CONNECTED)).handle("GET", "/status")!!.json!!)
        assertEquals(true, j.getBoolean("paired"))
        assertEquals(true, j.getBoolean("connected"))
        assertEquals("Living Room TV", j.getString("name"))
    }

    @Test
    fun keyOk() {
        val tv = FakeTv(TvState.CONNECTED)
        val r = module(tv).handle("POST", "/key/ok")!!
        assertEquals(204, r.status)
        assertNull(r.json)
        assertEquals(listOf(23), tv.sent)
    }

    @Test
    fun unknownKey() {
        val r = module(FakeTv(TvState.CONNECTED)).handle("POST", "/key/power")!!
        assertEquals(404, r.status)
        assertEquals("unknown_key", error(r))
    }

    @Test
    fun notPaired() {
        for (m in listOf(module(null), module(FakeTv(TvState.NOT_PAIRED)))) {
            val r = m.handle("POST", "/key/ok")!!
            assertEquals(503, r.status)
            assertEquals("not_paired", error(r))
        }
    }

    @Test
    fun unreachable() {
        for (tv in listOf(FakeTv(TvState.UNREACHABLE), FakeTv(TvState.CONNECTING), FakeTv(TvState.CONNECTED, ok = false))) {
            val r = module(tv).handle("POST", "/key/down")!!
            assertEquals(503, r.status)
            assertEquals("tv_unreachable", error(r))
        }
    }

    @Test
    fun getOnKeyIs404() {
        val tv = FakeTv(TvState.CONNECTED)
        assertNull(module(tv).handle("GET", "/key/ok"))
        assertEquals(emptyList<Int>(), tv.sent)
    }

    @Test
    fun keyCodesMatchSpec() {
        assertEquals(
            mapOf(
                "up" to 19, "down" to 20, "left" to 21, "right" to 22, "ok" to 23,
                "back" to 4, "home" to 3, "playpause" to 85, "volup" to 24, "voldown" to 25,
            ),
            TvKeys.codes,
        )
    }

    @Test
    fun otherPathsNotMine() {
        assertNull(module(null).handle("GET", "/nope"))
    }
}
