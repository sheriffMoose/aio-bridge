package com.mosherif.aiobridge.sdk

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DispatcherTest {
    private fun req(method: String, params: String = "{}") = """{"jsonrpc":"2.0","id":3,"method":"$method","params":$params}"""

    @Test
    fun resultWrapped() {
        val out = JSONObject(Dispatcher { _, _ -> mapOf("a" to 1) }.dispatch(req("level")))
        assertEquals("2.0", out.getString("jsonrpc"))
        assertEquals(3, out.getInt("id"))
        assertEquals(1, out.getJSONObject("result").getInt("a"))
    }

    @Test
    fun handlerGetsMethodAndParams() {
        var seen = ""
        Dispatcher { m, p -> seen = m + p.getString("k"); null }.dispatch(req("x", """{"k":"v"}"""))
        assertEquals("xv", seen)
    }

    @Test
    fun aioErrorKeepsCode() {
        val out = JSONObject(Dispatcher { _, _ -> throw AioError(7, "x", mapOf("why" to "y")) }.dispatch(req("m")))
        val e = out.getJSONObject("error")
        assertEquals(7, e.getInt("code"))
        assertEquals("x", e.getString("message"))
        assertEquals("y", e.getJSONObject("data").getString("why"))
        assertFalse(out.has("result"))
    }

    @Test
    fun crashIsInternal() {
        val out = JSONObject(Dispatcher { _, _ -> throw IllegalStateException("boom") }.dispatch(req("m")))
        assertEquals(Rpc.INTERNAL_ERROR, out.getJSONObject("error").getInt("code"))
    }

    @Test
    fun oversizedRequestRejected() {
        val big = "a".repeat(600 * 1024)
        val out = JSONObject(Dispatcher { _, _ -> null }.dispatch(req("m", """{"s":"$big"}""")))
        assertEquals(Rpc.INVALID_REQUEST, out.getJSONObject("error").getInt("code"))
    }

    @Test
    fun oversizedResultRejected() {
        val out = JSONObject(Dispatcher { _, _ -> "a".repeat(600 * 1024) }.dispatch(req("m")))
        assertEquals(Rpc.INTERNAL_ERROR, out.getJSONObject("error").getInt("code"))
    }

    @Test
    fun notJsonIsParseError() {
        val out = JSONObject(Dispatcher { _, _ -> null }.dispatch("{nope"))
        assertEquals(Rpc.PARSE_ERROR, out.getJSONObject("error").getInt("code"))
        assertEquals(JSONObject.NULL, out.get("id"))
    }
}
