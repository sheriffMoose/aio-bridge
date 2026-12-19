package com.mosherif.aiobridge.sdk

import org.json.JSONObject

/** The aio/1 JSON-RPC 2.0 envelope and error codes, shared by the hub and every module. */
object Rpc {
    const val PROTOCOL = "aio/1"
    const val MAX_BYTES = 512 * 1024

    const val PARSE_ERROR = -32700
    const val INVALID_REQUEST = -32600
    const val METHOD_NOT_FOUND = -32601
    const val INVALID_PARAMS = -32602
    const val INTERNAL_ERROR = -32603
    const val MODULE_UNAVAILABLE = -32001
    const val MODULE_TIMEOUT = -32002
    const val NOT_AUTHORISED = -32003

    /** Module-defined codes; anything else from a module is rewritten to [INTERNAL_ERROR] by the hub. */
    fun isModuleCode(code: Int) = code in 1..9999

    /** Maps, lists, JSONObjects and primitives become JSON; null becomes JSON null. */
    fun json(value: Any?): Any = if (value == null) JSONObject.NULL else JSONObject.wrap(value) ?: JSONObject.NULL

    fun result(id: Any?, result: Any?): String =
        JSONObject().put("jsonrpc", "2.0").put("id", json(id)).put("result", json(result)).toString()

    fun error(id: Any?, code: Int, message: String, data: Any? = null): String {
        val e = JSONObject().put("code", code).put("message", message)
        if (data != null) e.put("data", json(data))
        return JSONObject().put("jsonrpc", "2.0").put("id", json(id)).put("error", e).toString()
    }

    fun notification(method: String, params: JSONObject): String =
        JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params).toString()
}
