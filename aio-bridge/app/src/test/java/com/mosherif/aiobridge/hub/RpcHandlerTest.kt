package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.AioError
import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RpcHandlerTest {
    private val all = setOf("fake", "slow")
    private val granted = RpcHandler.Caller(all)

    private fun handler(vararg modules: Module, builtins: Map<String, RpcHandler.Builtin> = emptyMap()) =
        RpcHandler({ modules.toList() }, builtins, Executors.newCachedThreadPool())

    private fun req(method: String, params: String = "{}", id: String = "1") =
        """{"jsonrpc":"2.0",${if (id.isEmpty()) "" else "\"id\":$id,"}"method":"$method","params":$params}"""

    private fun code(out: String?) = JSONObject(out!!).getJSONObject("error").getInt("code")

    @Test
    fun callsModule() {
        val m = FakeModule { _, p -> p.getInt("x") * 2 }
        val out = JSONObject(handler(m).handle(req("fake.m", """{"x":4}"""), granted)!!)
        assertEquals(8, out.getInt("result"))
        assertEquals("m", m.calls.single().first)
    }

    @Test
    fun unknownMethod() {
        assertEquals(Rpc.METHOD_NOT_FOUND, code(handler(FakeModule()).handle(req("fake.nope"), granted)))
        assertEquals(Rpc.METHOD_NOT_FOUND, code(handler(FakeModule()).handle(req("other.m"), granted)))
    }

    @Test
    fun invalidParamsNotForwarded() {
        val m = FakeModule()
        assertEquals(Rpc.INVALID_PARAMS, code(handler(m).handle(req("fake.m", """{"x":"a"}"""), granted)))
        assertTrue(m.calls.isEmpty())
    }

    @Test
    fun notGranted() {
        val m = FakeModule()
        assertEquals(Rpc.NOT_AUTHORISED, code(handler(m).handle(req("fake.m", """{"x":1}"""), RpcHandler.Caller(setOf("tv")))))
        assertEquals(Rpc.NOT_AUTHORISED, code(handler(m).handle(req("fake.m", """{"x":1}"""), RpcHandler.Caller(null))))
        assertTrue(m.calls.isEmpty())
    }

    @Test
    fun publicBuiltinWithoutToken() {
        val h = handler(FakeModule(), builtins = mapOf("hub.health" to RpcHandler.Builtin(public = true) { _, _ -> "fine" }))
        assertEquals("fine", JSONObject(h.handle(req("hub.health"), RpcHandler.Caller(null))!!).getString("result"))
    }

    @Test
    fun privateBuiltinNeedsToken() {
        val h = handler(builtins = mapOf("rpc.discover" to RpcHandler.Builtin { _, _ -> "doc" }))
        assertEquals(Rpc.NOT_AUTHORISED, code(h.handle(req("rpc.discover"), RpcHandler.Caller(null))))
        assertEquals("doc", JSONObject(h.handle(req("rpc.discover"), RpcHandler.Caller(emptySet()))!!).getString("result"))
    }

    @Test
    fun notificationReturnsNull() {
        val m = FakeModule()
        assertNull(handler(m).handle(req("fake.m", """{"x":1}""", id = ""), granted))
        assertEquals(1, m.calls.size)
    }

    @Test
    fun slowModuleTimesOutAlone() {
        val slow = FakeModule("slow", timeoutMs = 200) { _, _ -> Thread.sleep(10_000) }
        val fast = FakeModule { _, _ -> "ok" }
        val h = handler(slow, fast)
        val t0 = System.currentTimeMillis()
        assertEquals(Rpc.MODULE_TIMEOUT, code(h.handle(req("slow.m", """{"x":1}"""), granted)))
        assertTrue(System.currentTimeMillis() - t0 < 1000)
        assertEquals("ok", JSONObject(h.handle(req("fake.m", """{"x":1}"""), granted)!!).getString("result"))
    }

    @Test
    fun moduleErrorPassesThrough() {
        val m = FakeModule { _, _ -> throw AioError(2, "not_paired") }
        val e = JSONObject(handler(m).handle(req("fake.m", """{"x":1}"""), granted)!!).getJSONObject("error")
        assertEquals(2, e.getInt("code"))
        assertEquals("not_paired", e.getString("message"))
    }

    @Test
    fun foreignErrorCodeRewritten() {
        val m = FakeModule { _, _ -> throw AioError(-32003, "pretending") }
        assertEquals(Rpc.INTERNAL_ERROR, code(handler(m).handle(req("fake.m", """{"x":1}"""), granted)))
    }

    @Test
    fun unavailableModule() {
        assertEquals(Rpc.MODULE_UNAVAILABLE, code(handler(FakeModule(available = false)).handle(req("fake.m", """{"x":1}"""), granted)))
    }

    @Test
    fun hubErrorKeepsHubCode() {
        val m = FakeModule { _, _ -> throw HubError(Rpc.MODULE_UNAVAILABLE, "died") }
        assertEquals(Rpc.MODULE_UNAVAILABLE, code(handler(m).handle(req("fake.m", """{"x":1}"""), granted)))
    }

    @Test
    fun malformedRequests() {
        val h = handler(FakeModule())
        assertEquals(Rpc.PARSE_ERROR, code(h.handle("{nope", granted)))
        assertEquals(Rpc.INVALID_REQUEST, code(h.handle("""[{"jsonrpc":"2.0","id":1,"method":"fake.m"}]""", granted)))
        assertEquals(Rpc.INVALID_REQUEST, code(h.handle("""{"jsonrpc":"2.0","id":1,"method":"fake.m","params":[1]}""", granted)))
        assertEquals(Rpc.INVALID_REQUEST, code(h.handle("""{"jsonrpc":"1.0","id":1,"method":"fake.m"}""", granted)))
    }
}
