package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpFrontTest {
    private val tokens = TokenStore(MemoryKeyValue())
    private val module = FakeModule { _, p -> p.getInt("x") + 1 }
    private val front =
        HttpFront(
            RpcHandler({ listOf(module) }, mapOf("hub.health" to RpcHandler.Builtin(public = true) { _, _ -> "ok" }), Executors.newCachedThreadPool()),
            tokens,
        ).apply { widgets["battery"] = { "{\"summary\":\"ok\"}" } }
    private val call = """{"jsonrpc":"2.0","id":1,"method":"fake.m","params":{"x":1}}"""

    @Test
    fun rejectsForeignHost() {
        assertEquals(403, front.respond("POST", "/rpc", "evil.com:8770", null, null, call).status)
        assertEquals(403, front.respond("POST", "/rpc", null, null, null, call).status)
    }

    @Test
    fun allowsLoopbackHosts() {
        assertEquals(200, front.respond("POST", "/rpc", "127.0.0.1:8770", null, null, call).status)
        assertEquals(200, front.respond("POST", "/rpc", "localhost:8770", null, null, call).status)
    }

    @Test
    fun rpcRoundTripWithBearer() {
        val t = tokens.issue("p", "http://a", setOf("fake"))
        val r = front.respond("POST", "/rpc", "127.0.0.1:8770", "http://a", "Bearer $t", call)
        assertEquals(200, r.status)
        assertEquals(2, JSONObject(r.json!!).getInt("result"))
    }

    @Test
    fun tokenFromOtherOriginIsUnauthorised() {
        val t = tokens.issue("p", "http://a", setOf("fake"))
        val r = front.respond("POST", "/rpc", "127.0.0.1:8770", "http://evil", "Bearer $t", call)
        assertEquals(Rpc.NOT_AUTHORISED, JSONObject(r.json!!).getJSONObject("error").getInt("code"))
    }

    @Test
    fun publicMethodWithoutToken() {
        val r = front.respond("POST", "/rpc", "127.0.0.1:8770", null, null, """{"jsonrpc":"2.0","id":1,"method":"hub.health"}""")
        assertEquals("ok", JSONObject(r.json!!).getString("result"))
    }

    @Test
    fun notificationIs204() {
        val t = tokens.issue("p", null, setOf("fake"))
        val r = front.respond("POST", "/rpc", "127.0.0.1:8770", null, "Bearer $t", """{"jsonrpc":"2.0","method":"fake.m","params":{"x":1}}""")
        assertEquals(204, r.status)
    }

    @Test
    fun preflightAndOtherPaths() {
        assertEquals(204, front.respond("OPTIONS", "/rpc", "127.0.0.1:8770", "http://a", null, "").status)
        assertEquals(404, front.respond("GET", "/tv/status", "127.0.0.1:8770", null, null, "").status)
        assertEquals(404, front.respond("GET", "/rpc", "127.0.0.1:8770", null, null, "").status)
    }

    @Test
    fun widgetNeedsATokenAllowedForItsModule() {
        val ok = tokens.issue("Battery Status", "http://glasses.app", setOf("battery"))
        val other = tokens.issue("TV Remote", "http://glasses.app", setOf("tv"))
        val get = { q: String? -> front.respond("GET", "/widget/battery", "127.0.0.1:8770", null, null, "", q).status }
        assertEquals(200, get("token=$ok")) // the Even app sends no Origin: any origin's token is fine here
        assertEquals(401, get(null))
        assertEquals(401, get("token=nope"))
        assertEquals(403, get("token=$other"))
        assertEquals(404, front.respond("GET", "/widget/tv", "127.0.0.1:8770", null, null, "", "token=$other").status)
        assertEquals(403, front.respond("GET", "/widget/battery", "evil.com", null, null, "", "token=$ok").status)
    }
}
