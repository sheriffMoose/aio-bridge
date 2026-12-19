package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.core.BridgeResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class TvModuleTest {
    private class FakeTv(
        @Volatile override var state: TvState,
        private val ok: Boolean = true,
        override val info: TvInfo = TvInfo(),
    ) : TvLink {
        val sent = mutableListOf<Int>()

        override fun send(keyCode: Int): Boolean {
            if (state != TvState.CONNECTED || !ok) return false
            sent += keyCode
            return true
        }
    }

    private var disconnects = 0
    private var connects = 0

    private fun module(tv: FakeTv?, name: String? = "Living Room TV") = TvModule({ tv }, { name }, { disconnects++ }, { connects++ })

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
        val r = module(FakeTv(TvState.CONNECTED)).handle("POST", "/key/rewind")!!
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
                "back" to 4, "home" to 3, "playpause" to 85, "volup" to 24, "voldown" to 25, "mute" to 164, "power" to 26,
            ),
            TvKeys.codes,
        )
    }

    @Test
    fun otherPathsNotMine() {
        assertNull(module(null).handle("GET", "/nope"))
    }

    @Test
    fun disconnect() {
        val r = module(FakeTv(TvState.CONNECTED)).handle("POST", "/disconnect")!!
        assertEquals(204, r.status)
        assertEquals(1, disconnects)
    }

    @Test
    fun connect() {
        // The plugin's Connection button reconnects after a Disconnect without sending a TV key.
        val r = module(null).handle("POST", "/connect")!!
        assertEquals(204, r.status)
        assertEquals(1, connects)
    }

    @Test
    fun keyWaitsForReconnect() {
        val tv = FakeTv(TvState.CONNECTING)
        Thread {
            Thread.sleep(200)
            tv.state = TvState.CONNECTED
        }.start()
        assertEquals(204, module(tv).handle("POST", "/key/ok")!!.status)
        assertEquals(listOf(23), tv.sent)
    }

    @Test
    fun disconnectedTvStaysPaired() {
        // After Disconnect there is no session, but the TV is still paired: the plugin must not ask to pair again.
        val j = JSONObject(module(null, "Bedroom TV 2").handle("GET", "/status")!!.json!!)
        assertEquals(true, j.getBoolean("paired"))
        assertEquals(false, j.getBoolean("connected"))
    }

    @Test
    fun onlyKeysReconnect() {
        // The plugin polls /status every 2 s; that must not undo a Disconnect.
        val m = module(FakeTv(TvState.CONNECTED))
        m.handle("GET", "/status")
        assertEquals(0, connects)
        m.handle("POST", "/key/ok")
        assertEquals(1, connects)
    }

    @Test
    fun keyGivesUpBeforeThePluginDoes() {
        // The plugin aborts a key after 2 s; the bridge must answer first or the key lands late and twice.
        val t0 = System.currentTimeMillis()
        assertEquals(503, module(FakeTv(TvState.CONNECTING)).handle("POST", "/key/ok")!!.status)
        assertTrue(System.currentTimeMillis() - t0 < 1800)
    }

    @Test
    fun statusIncludesTvInfo() {
        val tv = FakeTv(TvState.CONNECTED, info = TvInfo(volume = 12, volumeMax = 100, muted = false, app = "com.netflix.ninja"))
        val j = JSONObject(module(tv).handle("GET", "/status")!!.json!!)
        assertEquals(12, j.getInt("volume"))
        assertEquals(100, j.getInt("volumeMax"))
        assertEquals(false, j.getBoolean("muted"))
        assertEquals("com.netflix.ninja", j.getString("app"))
    }

    @Test
    fun statusWithoutInfoHasNulls() {
        val j = JSONObject(module(FakeTv(TvState.CONNECTED)).handle("GET", "/status")!!.json!!)
        assertEquals(true, j.isNull("volume"))
        assertEquals(true, j.isNull("app"))
    }
}
