package com.mosherif.aiobridge.sdk

import org.json.JSONObject

/** Turns one JSON-RPC request into one response by calling [handle]; never throws. */
class Dispatcher(private val handle: (method: String, params: JSONObject) -> Any?) {
    fun dispatch(requestJson: String): String {
        if (requestJson.toByteArray().size > Rpc.MAX_BYTES) return Rpc.error(null, Rpc.INVALID_REQUEST, "request over 512 KB")
        val req = try {
            JSONObject(requestJson)
        } catch (e: Exception) {
            return Rpc.error(null, Rpc.PARSE_ERROR, "not JSON")
        }
        val id = req.opt("id")
        val method = req.optString("method")
        val params = req.opt("params") ?: JSONObject()
        if (req.optString("jsonrpc") != "2.0" || method.isEmpty() || params !is JSONObject) {
            return Rpc.error(id, Rpc.INVALID_REQUEST, "not a JSON-RPC 2.0 request with by-name params")
        }
        val out = try {
            Rpc.result(id, handle(method, params))
        } catch (e: AioError) {
            Rpc.error(id, e.code, e.message ?: "error", e.data)
        } catch (e: Throwable) {
            Rpc.error(id, Rpc.INTERNAL_ERROR, e.message ?: e.javaClass.simpleName)
        }
        return if (out.toByteArray().size > Rpc.MAX_BYTES) Rpc.error(id, Rpc.INTERNAL_ERROR, "result over 512 KB") else out
    }
}
