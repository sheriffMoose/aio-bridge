package com.mosherif.aiobridge.tv

import com.mosherif.aiobridge.hub.RpcHandler
import com.mosherif.aiobridge.sdk.AioError
import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TvRpcModuleTest {
    private class FakeTv(@Volatile override var state: TvState, private val ok: Boolean = true) : TvLink {
        val sent = mutableListOf<Int>()

        override fun send(keyCode: Int): Boolean {
            if (state != TvState.CONNECTED || !ok) return false
            sent += keyCode
            return true
        }
    }

    private var disconnects = 0
    private var connects = 0
    private var tv: FakeTv? = null
    private var name: String? = "Living Room TV"

    private val module = TvRpcModule({ tv }, { name }, { disconnects++ }, { connects++ })

    private fun key(k: String) = module.call("key", JSONObject().put("key", k))

    private fun status() = module.call("status", JSONObject()) as JSONObject

    private fun errorCode(block: () -> Unit): Int {
        try {
            block()
        } catch (e: AioError) {
            return e.code
        }
        fail("no AioError")
        return 0
    }

    @Test
    fun statusUnpaired() {
        name = null
        val j = status()
        assertEquals(false, j.getBoolean("paired"))
        assertEquals(false, j.getBoolean("connected"))
        assertTrue(j.isNull("name"))
    }

    @Test
    fun statusConnected() {
        tv = FakeTv(TvState.CONNECTED)
        val j = status()
        assertEquals(true, j.getBoolean("paired"))
        assertEquals(true, j.getBoolean("connected"))
        assertEquals("Living Room TV", j.getString("name"))
    }

    @Test
    fun keyOk() {
        tv = FakeTv(TvState.CONNECTED)
        assertNull(key("ok"))
        assertEquals(listOf(23), tv!!.sent)
    }

    @Test
    fun unknownKeyIsInvalidParams() {
        val h = RpcHandler({ listOf(module) }, emptyMap(), Executors.newCachedThreadPool())
        val out = h.handle("""{"jsonrpc":"2.0","id":1,"method":"tv.key","params":{"key":"rewind"}}""", RpcHandler.Caller(setOf("tv")))
        assertEquals(Rpc.INVALID_PARAMS, JSONObject(out!!).getJSONObject("error").getInt("code"))
    }

    @Test
    fun notPaired() {
        assertEquals(TvRpcModule.NOT_PAIRED, errorCode { key("ok") })
        tv = FakeTv(TvState.NOT_PAIRED)
        assertEquals(TvRpcModule.NOT_PAIRED, errorCode { key("ok") })
    }

    @Test
    fun unreachable() {
        for (t in listOf(FakeTv(TvState.UNREACHABLE), FakeTv(TvState.CONNECTING), FakeTv(TvState.CONNECTED, ok = false))) {
            tv = t
            assertEquals(TvRpcModule.TV_UNREACHABLE, errorCode { key("down") })
        }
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
    fun manifestListsMethodsAndKeys() {
        val m = module.manifest
        assertEquals("tv", m.getString("x-aio-id"))
        assertEquals("aio/1", m.getString("x-aio-protocol"))
        for (name in listOf("key", "status", "connect", "disconnect")) assertTrue(name, RpcHandler.methodSpec(m, name) != null)
        val keys = RpcHandler.methodSpec(m, "key")!!.getJSONArray("params").getJSONObject(0).getJSONObject("schema").getJSONArray("enum")
        assertEquals(TvKeys.codes.keys, (0 until keys.length()).map { keys.getString(it) }.toSet())
        assertTrue(m.getJSONObject("x-aio-events").has("state"))
    }

    @Test
    fun disconnectAndConnect() {
        module.call("disconnect", JSONObject())
        assertEquals(1, disconnects)
        module.call("connect", JSONObject())
        assertEquals(1, connects)
    }

    @Test
    fun keyWaitsForReconnect() {
        val t = FakeTv(TvState.CONNECTING).also { tv = it }
        Thread {
            Thread.sleep(200)
            t.state = TvState.CONNECTED
        }.start()
        key("ok")
        assertEquals(listOf(23), t.sent)
    }

    @Test
    fun disconnectedTvStaysPaired() {
        val j = status()
        assertEquals(true, j.getBoolean("paired"))
        assertEquals(false, j.getBoolean("connected"))
    }

    @Test
    fun onlyKeysReconnect() {
        tv = FakeTv(TvState.CONNECTED)
        status()
        assertEquals(0, connects)
        key("ok")
        assertEquals(1, connects)
    }

    @Test
    fun keyGivesUpBeforeThePluginDoes() {
        tv = FakeTv(TvState.CONNECTING)
        val t0 = System.currentTimeMillis()
        errorCode { key("ok") }
        assertTrue(System.currentTimeMillis() - t0 < 1800)
    }

    @Test
    fun stateEventOnChangeOnly() {
        val got = mutableListOf<Pair<String, JSONObject>>()
        module.setEventSink { e, p -> got += e to p }
        tv = FakeTv(TvState.CONNECTED)
        module.changed()
        module.changed() // same status: no second event
        tv = null
        module.changed()
        assertEquals(listOf("state", "state"), got.map { it.first })
        assertEquals(true, got[0].second.getBoolean("connected"))
        assertEquals(false, got[1].second.getBoolean("connected"))
    }

    private class FakePairing : TvPairing {
        var started: String? = null
        var paired: Triple<String, String, String>? = null
        val forgot = mutableListOf<String?>()
        val tvs = mutableListOf("Living Room TV" to "192.168.1.10", "Bedroom TV" to "192.168.1.20")
        var activeHost: String? = "192.168.1.10"
        var startFails = false

        override fun find(ms: Long) = listOf("Bedroom TV" to "192.168.1.20")

        override fun start(host: String) {
            if (startFails) throw PairingFailed("unreachable")
            started = host
        }

        override fun finish(host: String, name: String, code: String) {
            if (code != "ABC123") throw InvalidCodeException("bad")
            paired = Triple(host, name, code)
        }

        override fun paired() = tvs.toList()

        override fun active() = activeHost

        override fun use(host: String) = tvs.any { it.second == host }.also { if (it) activeHost = host }

        override fun forget(host: String?) {
            forgot += host
        }
    }

    private val pairing = FakePairing()
    private val pairable = TvRpcModule({ tv }, { name }, {}, {}, pairing)

    @Test
    fun findListsTvs() {
        val tvs = (pairable.call("find", JSONObject()) as JSONObject).getJSONArray("tvs")
        assertEquals("Bedroom TV", tvs.getJSONObject(0).getString("name"))
        assertEquals("192.168.1.20", tvs.getJSONObject(0).getString("host"))
    }

    @Test
    fun pairThenCode() {
        pairable.call("pair", JSONObject().put("host", "192.168.1.20").put("name", "Bedroom TV"))
        assertEquals("192.168.1.20", pairing.started)
        pairable.call("code", JSONObject().put("code", "ABC123"))
        assertEquals(Triple("192.168.1.20", "Bedroom TV", "ABC123"), pairing.paired)
    }

    @Test
    fun wrongCodeCanBeRetyped() {
        pairable.call("pair", JSONObject().put("host", "192.168.1.20"))
        assertEquals(TvRpcModule.WRONG_CODE, errorCode { pairable.call("code", JSONObject().put("code", "nope")) })
        pairable.call("code", JSONObject().put("code", "ABC123"))
        assertEquals("192.168.1.20", pairing.paired?.second) // no name given: the host stands in
    }

    @Test
    fun codeWithoutPairFails() {
        assertEquals(TvRpcModule.PAIR_FAILED, errorCode { pairable.call("code", JSONObject().put("code", "ABC123")) })
    }

    @Test
    fun unreachableTvFailsToPair() {
        pairing.startFails = true
        assertEquals(TvRpcModule.PAIR_FAILED, errorCode { pairable.call("pair", JSONObject().put("host", "10.0.0.9")) })
    }

    @Test
    fun forgetForgets() {
        pairable.call("forget", JSONObject())
        pairable.call("forget", JSONObject().put("host", "192.168.1.20"))
        assertEquals(listOf(null, "192.168.1.20"), pairing.forgot)
    }

    @Test
    fun statusListsPairedTvs() {
        val tvs = (pairable.call("status", JSONObject()) as JSONObject).getJSONArray("tvs")
        assertEquals(2, tvs.length())
        assertEquals("Bedroom TV", tvs.getJSONObject(1).getString("name"))
        assertEquals(true, tvs.getJSONObject(0).getBoolean("active"))
        assertEquals(false, tvs.getJSONObject(1).getBoolean("active"))
        assertTrue(!status().has("tvs")) // no pairing support: an older plugin flow
    }

    @Test
    fun connectSwitchesToAPairedTv() {
        assertNull(pairable.call("connect", JSONObject().put("host", "192.168.1.20")))
        assertEquals("192.168.1.20", pairing.activeHost)
        assertEquals(TvRpcModule.NOT_PAIRED, errorCode { pairable.call("connect", JSONObject().put("host", "10.0.0.9")) })
    }

    @Test
    fun hostParamsPassValidation() {
        val h = RpcHandler({ listOf(pairable) }, emptyMap(), Executors.newCachedThreadPool())
        val out = h.handle("""{"jsonrpc":"2.0","id":1,"method":"tv.connect","params":{"host":"192.168.1.20"}}""", RpcHandler.Caller(setOf("tv")))
        assertTrue(!JSONObject(out!!).has("error"))
    }

    @Test
    fun manifestListsPairingMethods() {
        val names = (0 until pairable.manifest.getJSONArray("methods").length()).map {
            pairable.manifest.getJSONArray("methods").getJSONObject(it).getString("name")
        }
        assertTrue(names.containsAll(listOf("find", "pair", "code", "forget")))
    }
}
