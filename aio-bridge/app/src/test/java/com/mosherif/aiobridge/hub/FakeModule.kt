package com.mosherif.aiobridge.hub

import org.json.JSONArray
import org.json.JSONObject

/** A module with one method `m(x: integer)` (or as given) that records calls. */
class FakeModule(
    override val id: String = "fake",
    private val timeoutMs: Int? = null,
    override var available: Boolean = true,
    private val events: JSONObject = JSONObject(),
    private val answer: (String, JSONObject) -> Any? = { _, _ -> null },
) : Module {
    val calls = mutableListOf<Pair<String, JSONObject>>()
    var sink: ((String, JSONObject) -> Unit)? = null

    override val manifest: JSONObject =
        JSONObject()
            .put("openrpc", "1.3.2")
            .put("info", JSONObject().put("title", id).put("version", "1.0.0"))
            .put("x-aio-id", id)
            .put("x-aio-protocol", "aio/1")
            .put("x-aio-events", events)
            .put(
                "methods",
                JSONArray().put(
                    JSONObject()
                        .put("name", "m")
                        .put("params", JSONArray().put(JSONObject().put("name", "x").put("required", true).put("schema", JSONObject().put("type", "integer"))))
                        .put("result", JSONObject().put("name", "r").put("schema", JSONObject()))
                        .apply { if (timeoutMs != null) put("x-aio-timeout-ms", timeoutMs) },
                ),
            )

    override fun call(method: String, params: JSONObject): Any? {
        synchronized(calls) { calls += method to params }
        return answer(method, params)
    }

    override fun setEventSink(sink: ((String, JSONObject) -> Unit)?) {
        this.sink = sink
    }
}
