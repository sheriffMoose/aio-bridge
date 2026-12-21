package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenStoreTest {
    private val kv = MemoryKeyValue()
    private val tokens = TokenStore(kv)

    @Test
    fun issueThenCheck() {
        val t = tokens.issue("TV Remote", "http://a", setOf("tv"))
        assertEquals(64, t.length)
        val g = tokens.check(t, "http://a")!!
        assertEquals("TV Remote", g.name)
        assertEquals(setOf("tv"), g.modules)
    }

    @Test
    fun rejectsOtherOrigin() {
        val t = tokens.issue("TV Remote", "http://a", setOf("tv"))
        assertNull(tokens.check(t, "http://evil"))
        assertNull(tokens.check(t, null))
    }

    @Test
    fun nullOriginMatchesNullOnly() {
        val t = tokens.issue("x", null, setOf("tv"))
        assertNotNull(tokens.check(t, null))
        assertNull(tokens.check(t, "http://a"))
    }

    @Test
    fun unknownOrMissingTokenFails() {
        assertNull(tokens.check("nope", null))
        assertNull(tokens.check(null, null))
    }

    @Test
    fun revokedFails() {
        val t = tokens.issue("x", null, setOf("tv"))
        tokens.revoke(tokens.list().single().id)
        assertNull(tokens.check(t, null))
        assertTrue(tokens.list().isEmpty())
    }

    @Test
    fun reissuingSameNameReplacesOldGrant() {
        val old = tokens.issue("PC Stats", "http://a", setOf("pc"))
        tokens.issue("Other", "http://a", setOf("tv"))
        val new = tokens.issue("PC Stats", "http://b", setOf("pc"))
        assertEquals(listOf("Other", "PC Stats"), tokens.list().map { it.name }.sorted())
        assertNull(tokens.find(old))
        assertNotNull(tokens.find(new))
    }

    @Test
    fun storesOnlyHash() {
        val t = tokens.issue("x", null, setOf("tv"))
        assertFalse(kv.values().any { it.contains(t) })
    }

    @Test
    fun survivesRestart() {
        val t = tokens.issue("x", null, setOf("tv"))
        assertNotNull(TokenStore(kv).check(t, null))
    }

    @Test
    fun hashesForAModule() {
        val t = tokens.issue("Battery", null, setOf("battery"))
        tokens.issue("TV", null, setOf("tv"))
        val h = java.security.MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).joinToString("") { "%02x".format(it) }
        org.junit.Assert.assertEquals(listOf(h), tokens.hashes("battery"))
    }
}

class PairingTest {
    private val tokens = TokenStore(MemoryKeyValue())
    private val prompted = mutableListOf<Pairing.Request>()
    private val pairing = Pairing(tokens) { synchronized(prompted) { prompted += it } }

    private fun later(action: (Pairing.Request) -> Unit) =
        Thread {
            while (synchronized(prompted) { prompted.isEmpty() }) Thread.sleep(10)
            action(prompted.first())
        }.start()

    @Test
    fun approveReturnsToken() {
        later { pairing.approve(it.id) }
        val t = pairing.request("TV Remote", "http://a", setOf("tv"), 3000)
        assertEquals("TV Remote", prompted.single().name)
        assertEquals(setOf("tv"), tokens.check(t, "http://a")!!.modules)
        assertTrue(pairing.pending().isEmpty())
    }

    @Test
    fun denyReturnsNull() {
        later { pairing.deny(it.id) }
        assertNull(pairing.request("x", null, setOf("tv"), 3000))
    }

    @Test
    fun timeoutReturnsNull() {
        assertNull(pairing.request("x", null, setOf("tv"), 100))
        assertTrue(pairing.pending().isEmpty())
    }

    @Test
    fun builtinValidatesAndAnswers() {
        val h = RpcHandler({ emptyList() }, mapOf("hub.pair" to pairing.builtin(waitMs = 100)), Executors.newCachedThreadPool())
        fun call(params: String) =
            JSONObject(h.handle("""{"jsonrpc":"2.0","id":1,"method":"hub.pair","params":$params}""", RpcHandler.Caller(null))!!)
        assertEquals(Rpc.INVALID_PARAMS, call("""{"name":"","modules":["tv"]}""").getJSONObject("error").getInt("code"))
        assertEquals(Rpc.INVALID_PARAMS, call("""{"name":"x","modules":"tv"}""").getJSONObject("error").getInt("code"))
        val timedOut = call("""{"name":"x","modules":["tv"]}""").getJSONObject("error")
        assertEquals(Rpc.NOT_AUTHORISED, timedOut.getInt("code"))
    }

    @Test
    fun tokenBoundToCallerOrigin() {
        val h = RpcHandler({ emptyList() }, mapOf("hub.pair" to pairing.builtin(waitMs = 3000)), Executors.newCachedThreadPool())
        later { pairing.approve(it.id) }
        val body = """{"jsonrpc":"2.0","id":1,"method":"hub.pair","params":{"name":"TV Remote","modules":["tv"]}}"""
        val token = JSONObject(h.handle(body, RpcHandler.Caller(null, "http://plugin"))!!).getJSONObject("result").getString("token")
        assertEquals("http://plugin", prompted.single().origin)
        assertNotNull(tokens.check(token, "http://plugin"))
    }

    @Test
    fun waitsLongerThanTheModuleDefault() {
        // hub.pair waits up to a minute for the Allow tap; the 5 s module timeout must not cut it off
        assertTrue(pairing.builtin().timeoutMs > Pairing.WAIT_MS)
        assertTrue(EventHub().builtin().timeoutMs > EventHub.WAIT_MS)
    }

    @Test
    fun builtinTimeoutIsItsOwn() {
        val slow = RpcHandler.Builtin(public = true, timeoutMs = 2000) { _, _ -> Thread.sleep(300); "ok" }
        val h = RpcHandler({ emptyList() }, mapOf("hub.slow" to slow), Executors.newCachedThreadPool())
        val r = JSONObject(h.handle("""{"jsonrpc":"2.0","id":1,"method":"hub.slow"}""", RpcHandler.Caller(null))!!)
        assertEquals("ok", r.getString("result"))
    }

    @Test
    fun onePromptPerOrigin() {
        // a page can't stack Allow prompts: a second request from the same origin is refused while one waits
        val t = Thread { pairing.request("x", "http://a", setOf("tv"), 1000) }.apply { start() }
        while (pairing.pending().isEmpty()) Thread.sleep(10)
        assertNull(pairing.request("y", "http://a", setOf("tv"), 1000))
        assertEquals(1, prompted.size)
        t.join()
    }
}
