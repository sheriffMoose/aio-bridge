package com.mosherif.aiobridge.core

import org.json.JSONArray
import org.json.JSONObject

data class BridgeResponse(val status: Int, val json: String? = null)

/** A feature exposed to plugins under `/<name>/...`. Return null for paths it doesn't own. */
interface BridgeModule {
    val name: String

    fun handle(method: String, path: String): BridgeResponse?
}

class Router(private val modules: List<BridgeModule>, private val version: String) {
    fun route(method: String, path: String): BridgeResponse {
        if (path == "/health") {
            val body =
                JSONObject()
                    .put("ok", true)
                    .put("version", version)
                    .put("modules", JSONArray(modules.map { it.name }))
            return BridgeResponse(200, body.toString())
        }
        val module = modules.firstOrNull { path.startsWith("/${it.name}/") }
        return module?.handle(method, path.removePrefix("/${module.name}")) ?: NOT_FOUND
    }

    private companion object {
        val NOT_FOUND = BridgeResponse(404, """{"error":"not_found"}""")
    }
}
