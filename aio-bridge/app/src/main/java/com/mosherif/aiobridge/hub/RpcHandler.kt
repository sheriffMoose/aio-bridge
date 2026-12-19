package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.AioError
import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.json.JSONArray
import org.json.JSONObject

/** aio/1 dispatch: envelope checks, authorisation, params schema, then a module or a built-in, with a timeout. */
class RpcHandler(
    private val modules: () -> List<Module>,
    private val builtins: Map<String, Builtin>,
    private val executor: ExecutorService,
) {
    /** Who is calling: the module ids their token grants (null without a valid token) and the request's Origin. */
    data class Caller(val grant: Set<String>?, val origin: String? = null)

    /** A hub method (`rpc.*`, `hub.*`); [public] ones work without a token. Waiting ones set a longer [timeoutMs]. */
    class Builtin(
        val public: Boolean = false,
        val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        val run: (params: JSONObject, caller: Caller) -> Any?,
    )

    /** Returns the response JSON, or null for a notification (no `id`). */
    fun handle(body: String, caller: Caller): String? {
        val req =
            try {
                if (body.trimStart().startsWith("[")) return Rpc.error(null, Rpc.INVALID_REQUEST, "batches are not supported")
                JSONObject(body)
            } catch (e: Exception) {
                return Rpc.error(null, Rpc.PARSE_ERROR, "not JSON")
            }
        val notification = !req.has("id")
        val id = req.opt("id")
        val method = req.optString("method")
        val params = req.opt("params") ?: JSONObject()
        val out =
            if (req.optString("jsonrpc") != "2.0" || method.isEmpty() || params !is JSONObject) {
                Rpc.error(id, Rpc.INVALID_REQUEST, "not a JSON-RPC 2.0 request with by-name params")
            } else {
                run(id, method, params, caller)
            }
        return if (notification) null else out
    }

    private fun run(id: Any?, method: String, params: JSONObject, caller: Caller): String {
        builtins[method]?.let { b ->
            if (!b.public && caller.grant == null) return Rpc.error(id, Rpc.NOT_AUTHORISED, "pair first (hub.pair)")
            return answer(id, b.timeoutMs) { b.run(params, caller) }
        }
        val moduleId = method.substringBefore('.', "")
        val short = method.substringAfter('.', "")
        val module = modules().firstOrNull { it.id == moduleId }
        val spec = module?.let { methodSpec(it.manifest, short) } ?: return Rpc.error(id, Rpc.METHOD_NOT_FOUND, "no method $method")
        if (caller.grant?.contains(moduleId) != true) return Rpc.error(id, Rpc.NOT_AUTHORISED, "not allowed to use $moduleId")
        if (!module.available) return Rpc.error(id, Rpc.MODULE_UNAVAILABLE, "$moduleId is not available")
        Schema.check(paramsSchema(spec), params)?.let { return Rpc.error(id, Rpc.INVALID_PARAMS, it) }
        return answer(id, spec.optLong("x-aio-timeout-ms", DEFAULT_TIMEOUT_MS)) { module.call(short, params) }
    }

    private fun answer(id: Any?, timeoutMs: Long, work: () -> Any?): String {
        val future = executor.submit<Any?> { work() }
        return try {
            Rpc.result(id, future.get(timeoutMs, TimeUnit.MILLISECONDS))
        } catch (e: TimeoutException) {
            future.cancel(true)
            Rpc.error(id, Rpc.MODULE_TIMEOUT, "no answer within $timeoutMs ms")
        } catch (e: java.util.concurrent.ExecutionException) {
            when (val c = e.cause) {
                is HubError -> Rpc.error(id, c.code, c.message ?: "error")
                is AioError ->
                    if (Rpc.isModuleCode(c.code)) Rpc.error(id, c.code, c.message ?: "error", c.data)
                    else Rpc.error(id, Rpc.INTERNAL_ERROR, "module used reserved code ${c.code}")
                else -> Rpc.error(id, Rpc.INTERNAL_ERROR, c?.message ?: "error")
            }
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L

        fun methodSpec(manifest: JSONObject, name: String): JSONObject? {
            val methods = manifest.optJSONArray("methods") ?: return null
            return (0 until methods.length()).map { methods.getJSONObject(it) }.firstOrNull { it.optString("name") == name }
        }

        /** OpenRPC lists params by name; aio/1 checks them as one object that allows nothing else. */
        fun paramsSchema(spec: JSONObject): JSONObject {
            val props = JSONObject()
            val required = JSONArray()
            val list = spec.optJSONArray("params") ?: JSONArray()
            for (i in 0 until list.length()) {
                val p = list.getJSONObject(i)
                props.put(p.getString("name"), p.optJSONObject("schema") ?: JSONObject())
                if (p.optBoolean("required")) required.put(p.getString("name"))
            }
            return JSONObject().put("type", "object").put("properties", props).put("required", required).put("additionalProperties", false)
        }
    }
}
