package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything behind `POST /rpc`, without Android: the modules, events, tokens, pairing and the built-in methods
 * `hub.health`, `hub.pair`, `hub.events` and `rpc.discover`.
 */
class Hub(
    private val version: String,
    private val modules: () -> List<Module>,
    kv: KeyValue,
    prompt: (Pairing.Request) -> Unit,
) {
    val events = EventHub()
    val tokens = TokenStore(kv)
    val pairing = Pairing(tokens, prompt)

    val rpc =
        RpcHandler(
            modules,
            mapOf(
                "hub.health" to RpcHandler.Builtin(public = true) { _, _ -> health() },
                "hub.pair" to pairing.builtin(),
                "hub.events" to events.builtin(),
                "rpc.discover" to RpcHandler.Builtin { _, _ -> discover() },
            ),
            Executors.newCachedThreadPool(),
        )

    val front = HttpFront(rpc, tokens)

    /** What users call module [id]: its manifest title, or the id when it is gone. */
    fun title(id: String) = modules().firstOrNull { it.id == id }?.manifest?.optJSONObject("info")?.optString("title")?.takeIf { it.isNotBlank() } ?: id

    /** Connects a module's events to the event hub (call for every module the hub serves). */
    fun attach(module: Module) = module.setEventSink(events.sinkFor(module.id))

    private fun health() =
        JSONObject()
            .put("protocol", Rpc.PROTOCOL)
            .put("version", version)
            .put(
                "modules",
                JSONArray(
                    modules().map {
                        JSONObject()
                            .put("id", it.id)
                            .put("version", it.manifest.optJSONObject("info")?.optString("version") ?: "")
                            .put("state", if (it.available) "ready" else "unavailable")
                    },
                ),
            )

    /** One OpenRPC document for every module: method names get their module prefix. */
    private fun discover(): JSONObject {
        val methods = JSONArray()
        val events = JSONObject()
        for (m in modules()) {
            val info = m.manifest.optJSONObject("info") ?: JSONObject()
            val tag = JSONObject().put("id", m.id).put("version", info.optString("version"))
            m.manifest.optJSONArray("methods")?.let { list ->
                for (i in 0 until list.length()) {
                    val spec = JSONObject(list.getJSONObject(i).toString())
                    methods.put(spec.put("name", "${m.id}.${spec.getString("name")}").put("x-aio-module", tag))
                }
            }
            m.manifest.optJSONObject("x-aio-events")?.let { e -> e.keys().forEach { events.put("${m.id}.$it", e.get(it)) } }
        }
        return JSONObject()
            .put("openrpc", "1.3.2")
            .put("info", JSONObject().put("title", "AIO Bridge").put("version", version))
            .put("x-aio-protocol", Rpc.PROTOCOL)
            .put("methods", methods)
            .put("x-aio-events", events)
    }
}
